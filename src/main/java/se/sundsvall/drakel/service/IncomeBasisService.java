package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.HouseholdChild;
import generated.se.sundsvall.caremanagement.HouseholdIdentifiers;
import generated.se.sundsvall.financialaid.FinancialAidResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.financialaid.FinancialAidIntegration;
import se.sundsvall.drakel.service.incomerules.AgencyAnswer;
import se.sundsvall.drakel.service.incomerules.ApplicantRole;
import se.sundsvall.drakel.service.incomerules.ClassifiedAgencyAnswer;
import se.sundsvall.drakel.service.incomerules.IncomeRulesEvaluator;
import se.sundsvall.drakel.service.incomerules.IncomeRulesResult;
import se.sundsvall.drakel.service.incomerules.SsbtekAvailability;
import se.sundsvall.drakel.service.incomerules.SsbtekIncome;
import se.sundsvall.drakel.service.incomerules.SsbtekIncomeExtractor;
import se.sundsvall.drakel.service.incomerules.StudiehjalpSeptemberRule;
import tools.jackson.databind.json.JsonMapper;

import static java.util.Comparator.naturalOrder;
import static java.util.Optional.ofNullable;
import static java.util.stream.Stream.concat;
import static org.springframework.util.StringUtils.hasText;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toCalculationRequest;
import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toDayCheckBasis;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

/**
 * Prepares the income basis of a financial assistance errand: reads the household's SSBTEK data through financial-aid,
 * runs the income rules over it, and posts the result to care-management's calculation prepare. The agency data never
 * becomes a process variable; only whether it could be read does.
 */
@Service
public class IncomeBasisService {

	// Blank rather than an empty list: an empty list reads as "this month has no incomes" and would clear the rows the
	// previous run transferred.
	private static final String NO_CLASSIFIED_INCOMES = "";
	private static final String OFF_LIST_ACTION = "EJ_PA_LISTAN";
	static final String UNREADABLE_CHILDREN_TEXT = "SSBTEK kunde inte läsas för %d barn i hushållet – personnummer saknas, kontrollera barnens inkomster för hand";
	static final String UNREADABLE_CO_APPLICANT_TEXT = "Medsökandens inkomster kunde inte läsas: personnummer saknas";
	private static final String NO_APPLICANT_PERSONAL_NUMBER_MESSAGE = "No personal number could be resolved for the applicant on errand %s";

	private static final Logger LOG = LoggerFactory.getLogger(IncomeBasisService.class);

	private final CareManagementIntegration careManagementIntegration;
	private final FinancialAidIntegration financialAidIntegration;
	private final IncomeRulesEvaluator incomeRulesEvaluator;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	IncomeBasisService(final CareManagementIntegration careManagementIntegration, final FinancialAidIntegration financialAidIntegration,
		final IncomeRulesEvaluator incomeRulesEvaluator, final JsonMapper jsonMapper, final Clock clock) {
		this.careManagementIntegration = careManagementIntegration;
		this.financialAidIntegration = financialAidIntegration;
		this.incomeRulesEvaluator = incomeRulesEvaluator;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	/**
	 * Reads the household's SSBTEK basis, runs the income rules and prepares the calculation. A call that fails is thrown
	 * to be retried and only on the last attempt prepared as a read failure; an agency that answers with an error is
	 * prepared as a read failure at once.
	 *
	 * @return true when prepared as a read failure
	 */
	public boolean prepareIncomeBasis(final String municipalityId, final String namespace, final String errandId, final String applicant, final String coApplicant,
		final YearMonth applicationMonth, final LocalDate fromDate, final LocalDate toDate, final boolean lastAttempt) {

		final var household = getHouseholdWithApplicant(municipalityId, namespace, errandId);

		final HouseholdBasis basis;
		try {
			basis = readHouseholdBasis(municipalityId, errandId, household, coApplicant, applicationMonth, fromDate, toDate);
		} catch (final NonRetryableException e) {
			throw e;
		} catch (final RuntimeException e) {
			if (!lastAttempt) {
				throw e;
			}
			LOG.warn("SSBTEK could not be read and no retries remain - preparing the calculation as a read failure: {}", toIncidentText(e));
			prepareCalculationAsReadFailure(municipalityId, namespace, errandId, applicant, coApplicant, applicationMonth);
			return true;
		}

		final var readFailures = collectReadFailures(basis);
		if (!readFailures.isEmpty()) {
			LOG.warn("An income-bearing agency could not answer ({}) - skipping the income rules this run", String.join(", ", readFailures));
			prepareCalculationAsReadFailure(municipalityId, namespace, errandId, applicant, coApplicant, applicationMonth);
			return true;
		}

		prepareCalculation(municipalityId, namespace, errandId, applicant, coApplicant, applicationMonth, fromDate, toDate, household, basis);
		return false;
	}

	/**
	 * The household's personal numbers, read per run rather than carried in the process. An applicant without one cannot
	 * be looked up in SSBTEK. That is a fault on the errand that no retry fixes, so it raises an incident at once rather
	 * than reading as a read failure.
	 */
	private HouseholdIdentifiers getHouseholdWithApplicant(final String municipalityId, final String namespace, final String errandId) {
		final var household = careManagementIntegration.getHouseholdIdentifiers(municipalityId, namespace, errandId);
		if (!hasText(household.getApplicantPersonId())) {
			throw new NonRetryableException(NO_APPLICANT_PERSONAL_NUMBER_MESSAGE.formatted(errandId));
		}
		return household;
	}

	/**
	 * In October the applicant and the children are read from June on, one window that serves both the income rules and
	 * the studiehjälp September rule. It ends at the end of October, or today when earlier, since financial-aid refuses an
	 * end in the future.
	 */
	private HouseholdBasis readHouseholdBasis(final String municipalityId, final String errandId, final HouseholdIdentifiers household, final String coApplicant,
		final YearMonth applicationMonth, final LocalDate fromDate, final LocalDate toDate) {
		final var window = toApplicantAndChildrenWindow(applicationMonth, fromDate, toDate, LocalDate.now(clock));
		return new HouseholdBasis(
			financialAidIntegration.getFinancialAidBasis(municipalityId, household.getApplicantPersonId(), window.fromDate(), window.toDate()),
			readCoApplicantBasis(municipalityId, errandId, household, coApplicant, fromDate, toDate),
			readChildBases(municipalityId, household, window.fromDate(), window.toDate()));
	}

	private static ReadWindow toApplicantAndChildrenWindow(final YearMonth applicationMonth, final LocalDate fromDate, final LocalDate toDate, final LocalDate today) {
		if (!StudiehjalpSeptemberRule.appliesTo(applicationMonth)) {
			return new ReadWindow(fromDate, toDate);
		}
		final var from = Stream.of(fromDate, StudiehjalpSeptemberRule.toFirstMonthToRead(applicationMonth).atDay(1)).min(naturalOrder()).orElseThrow();
		final var endOfMonthSoFar = Stream.of(applicationMonth.atEndOfMonth(), today).min(naturalOrder()).orElseThrow();
		final var to = Stream.of(toDate, endOfMonthSoFar).max(naturalOrder()).orElseThrow();
		return new ReadWindow(from, to);
	}

	/**
	 * Read only for the co-applicant the process names. One care-management has no personal number for is not read and
	 * becomes an unhandled item. One the process does not name has no column in the calculation, so it is not read either.
	 */
	private FinancialAidResponse readCoApplicantBasis(final String municipalityId, final String errandId, final HouseholdIdentifiers household,
		final String coApplicant, final LocalDate fromDate, final LocalDate toDate) {
		if (!hasText(coApplicant)) {
			if (hasText(household.getCoApplicantPersonId())) {
				LOG.warn("care-management names a co-applicant on errand {} that the process does not - the co-applicant is not read", sanitizeForLogging(errandId));
			}
			return new FinancialAidResponse();
		}
		if (!hasText(household.getCoApplicantPersonId())) {
			return new FinancialAidResponse();
		}
		return financialAidIntegration.getFinancialAidBasis(municipalityId, household.getCoApplicantPersonId(), fromDate, toDate);
	}

	private static boolean lacksCoApplicantPersonalNumber(final String coApplicant, final HouseholdIdentifiers household) {
		return hasText(coApplicant) && !hasText(household.getCoApplicantPersonId());
	}

	/**
	 * A child's incomes go through the same rules as the adults'. care-management transfers them on the applicant's column.
	 */
	private List<ChildBasis> readChildBases(final String municipalityId, final HouseholdIdentifiers household, final LocalDate fromDate, final LocalDate toDate) {
		return streamReadableChildren(household)
			.map(child -> new ChildBasis(child.getPartyId(), financialAidIntegration.getFinancialAidBasis(municipalityId, child.getPersonId(), fromDate, toDate)))
			.toList();
	}

	private static Stream<HouseholdChild> streamReadableChildren(final HouseholdIdentifiers household) {
		return streamChildrenWithPartyId(household)
			.filter(child -> hasText(child.getPersonId()));
	}

	// A child without a party id cannot be placed in the calculation.
	private static Stream<HouseholdChild> streamChildrenWithPartyId(final HouseholdIdentifiers household) {
		return ofNullable(household.getChildren()).orElseGet(List::of).stream()
			.filter(child -> hasText(child.getPartyId()));
	}

	private static List<String> collectReadFailures(final HouseholdBasis basis) {
		return basis.streamMemberBases()
			.flatMap(memberBasis -> SsbtekAvailability.describeReadFailures(memberBasis).stream())
			.distinct()
			.toList();
	}

	private void prepareCalculationAsReadFailure(final String municipalityId, final String namespace, final String errandId, final String applicant,
		final String coApplicant, final YearMonth applicationMonth) {

		careManagementIntegration.prepareCalculation(municipalityId, namespace, toCalculationRequest(errandId, applicationMonth, applicant, coApplicant)
			.classifiedIncomes(NO_CLASSIFIED_INCOMES)
			.unhandledIncomes(List.of())
			.changeWarnings(List.of())
			.ssbtekError(true));
	}

	private void prepareCalculation(final String municipalityId, final String namespace, final String errandId, final String applicant, final String coApplicant,
		final YearMonth applicationMonth, final LocalDate fromDate, final LocalDate toDate, final HouseholdIdentifiers household, final HouseholdBasis basis) {

		final var incomes = selectRuleIncomes(collectIncomes(basis), applicationMonth, fromDate, toDate);
		final var result = incomeRulesEvaluator.evaluate(incomes, collectAnswers(basis), applicationMonth);
		final var unhandled = collectUnhandledIncomes(result, household, coApplicant);
		final var changeWarnings = collectStudiehjalpWarnings(basis, applicationMonth);

		careManagementIntegration.prepareCalculation(municipalityId, namespace, toCalculationRequest(errandId, applicationMonth, applicant, coApplicant)
			.classifiedIncomes(jsonMapper.writeValueAsString(result.classified()))
			.unhandledIncomes(unhandled)
			.changeWarnings(changeWarnings)
			.ssbtekError(false)
			.dayCheckBasis(toDayCheckBasis(SsbtekIncomeExtractor.extractDayCheckFacts(basis.applicantBasis()))));

		LOG.info("Income basis prepared ({} children read, {} transferable incomes, {} unhandled, {} change warnings)",
			basis.childBases().size(), result.classified().size(), unhandled.size(), changeWarnings.size());
	}

	private static List<SsbtekIncome> collectIncomes(final HouseholdBasis basis) {
		final var incomes = new ArrayList<>(SsbtekIncomeExtractor.extractIncomes(basis.applicantBasis(), ApplicantRole.APPLICANT));
		incomes.addAll(SsbtekIncomeExtractor.extractIncomes(basis.coApplicantBasis(), ApplicantRole.CO_APPLICANT));
		basis.childBases().forEach(child -> SsbtekIncomeExtractor.extractIncomes(child.basis(), ApplicantRole.CHILD).stream()
			.map(income -> income.toChild(child.partyId()))
			.forEach(incomes::add));
		return incomes;
	}

	/** The rules see the process's window only, also when October read further back. An income without a date is kept. */
	private static List<SsbtekIncome> selectRuleIncomes(final List<SsbtekIncome> incomes, final YearMonth applicationMonth, final LocalDate fromDate, final LocalDate toDate) {
		if (!StudiehjalpSeptemberRule.appliesTo(applicationMonth)) {
			return incomes;
		}
		return incomes.stream()
			.filter(income -> isWithin(income.getAttributionDate(), fromDate, toDate))
			.toList();
	}

	private static boolean isWithin(final LocalDate date, final LocalDate fromDate, final LocalDate toDate) {
		return (date == null) || (!date.isBefore(fromDate) && !date.isAfter(toDate));
	}

	private static List<AgencyAnswer> collectAnswers(final HouseholdBasis basis) {
		return basis.streamMemberBases()
			.flatMap(memberBasis -> SsbtekIncomeExtractor.extractAnswers(memberBasis).stream())
			.toList();
	}

	private static List<String> collectUnhandledIncomes(final IncomeRulesResult result, final HouseholdIdentifiers household, final String coApplicant) {
		final var unhandled = new ArrayList<String>();
		unhandled.addAll(toFlaggedIncomeTexts(result));
		unhandled.addAll(toUnverifiableAnswerTexts(result));
		if (lacksCoApplicantPersonalNumber(coApplicant, household)) {
			unhandled.add(UNREADABLE_CO_APPLICANT_TEXT);
		}
		final var unreadable = countUnreadableChildren(household);
		if (unreadable > 0) {
			unhandled.add(UNREADABLE_CHILDREN_TEXT.formatted(unreadable));
		}
		return unhandled.stream().distinct().toList();
	}

	private static List<String> toFlaggedIncomeTexts(final IncomeRulesResult result) {
		return result.classified().stream()
			.filter(classified -> classified.warning() || OFF_LIST_ACTION.equals(classified.action()))
			.map(classified -> classified.income().benefit() + " (" + classified.action() + ")")
			.toList();
	}

	/**
	 * An organisation whose answer could not be verified is an unhandled item for the caseworker, never an absence of
	 * income: SSBTEK answering "I cannot say" must not read as "this person has nothing".
	 */
	private static List<String> toUnverifiableAnswerTexts(final IncomeRulesResult result) {
		return result.answers().stream()
			.filter(ClassifiedAgencyAnswer::isUnverifiable)
			.map(IncomeBasisService::toUnverifiableAnswerText)
			.toList();
	}

	/** A statement about our check, never about the applicant. */
	private static String toUnverifiableAnswerText(final ClassifiedAgencyAnswer classified) {
		final var organisation = classified.answer().organisation();
		if (!hasText(organisation)) {
			return "A-kassa (okänd organisation): kunde inte kontrolleras";
		}
		final var who = "A-kassa " + organisation;
		if (hasText(classified.rule())) {
			return who + ": kunde inte kontrolleras – " + classified.rule();
		}
		return who + ": kunde inte kontrolleras";
	}

	/** A child care-management names without a personal number has not been read, and the caseworker must know it. */
	private static long countUnreadableChildren(final HouseholdIdentifiers household) {
		return streamChildrenWithPartyId(household)
			.filter(child -> !hasText(child.getPersonId()))
			.count();
	}

	/** Studiehjälp is a youth's income, so the seasonal rule runs for every child as well as the applicant. */
	private static List<String> collectStudiehjalpWarnings(final HouseholdBasis basis, final YearMonth applicationMonth) {
		if (!StudiehjalpSeptemberRule.appliesTo(applicationMonth)) {
			return List.of();
		}
		final var warnings = concat(Stream.of(basis.applicantBasis()), basis.childBases().stream().map(ChildBasis::basis))
			.map(memberBasis -> StudiehjalpSeptemberRule.findWarning(applicationMonth, SsbtekIncomeExtractor.extractIncomes(memberBasis, ApplicantRole.APPLICANT)))
			.flatMap(Optional::stream)
			.distinct()
			.toList();
		LOG.info("Studiehjälp september rule evaluated (warning: {})", !warnings.isEmpty());
		return warnings;
	}

	private record ReadWindow(LocalDate fromDate, LocalDate toDate) {}

	private record ChildBasis(String partyId, FinancialAidResponse basis) {}

	private record HouseholdBasis(FinancialAidResponse applicantBasis, FinancialAidResponse coApplicantBasis, List<ChildBasis> childBases) {

		Stream<FinancialAidResponse> streamMemberBases() {
			return concat(Stream.of(applicantBasis, coApplicantBasis), childBases.stream().map(ChildBasis::basis));
		}
	}
}
