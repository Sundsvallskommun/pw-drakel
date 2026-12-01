package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.HouseholdChild;
import generated.se.sundsvall.caremanagement.HouseholdIdentifiers;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import se.sundsvall.drakel.service.incomerules.ChangeWarning;
import se.sundsvall.drakel.service.incomerules.ClassifiedAgencyAnswer;
import se.sundsvall.drakel.service.incomerules.IncomeRulesEvaluator;
import se.sundsvall.drakel.service.incomerules.IncomeRulesResult;
import se.sundsvall.drakel.service.incomerules.SsbtekAvailability;
import se.sundsvall.drakel.service.incomerules.SsbtekIncome;
import se.sundsvall.drakel.service.incomerules.SsbtekIncomeExtractor;
import se.sundsvall.drakel.service.incomerules.StudiehjalpSeptemberRule;
import tools.jackson.databind.json.JsonMapper;

import static java.util.Optional.ofNullable;
import static java.util.stream.Stream.concat;
import static org.springframework.util.StringUtils.hasText;
import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toCalculationRequest;
import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toDayCheckBasis;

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
	private static final String NO_APPLICANT_PERSONAL_NUMBER_MESSAGE = "No personal number could be resolved for the applicant on errand %s";

	private static final Logger LOG = LoggerFactory.getLogger(IncomeBasisService.class);

	private final CareManagementIntegration careManagementIntegration;
	private final FinancialAidIntegration financialAidIntegration;
	private final IncomeRulesEvaluator incomeRulesEvaluator;
	private final JsonMapper jsonMapper;

	IncomeBasisService(final CareManagementIntegration careManagementIntegration, final FinancialAidIntegration financialAidIntegration,
		final IncomeRulesEvaluator incomeRulesEvaluator, final JsonMapper jsonMapper) {
		this.careManagementIntegration = careManagementIntegration;
		this.financialAidIntegration = financialAidIntegration;
		this.incomeRulesEvaluator = incomeRulesEvaluator;
		this.jsonMapper = jsonMapper;
	}

	/**
	 * Reads the household's SSBTEK basis, runs the income rules and prepares the calculation. A call that fails is thrown
	 * to be retried and only on the last attempt prepared as a read failure; an agency that answers with an error is
	 * prepared as a read failure at once.
	 *
	 * @return true when prepared as a read failure
	 */
	public boolean prepareIncomeBasis(final String municipalityId, final String namespace, final String errandId, final String applicant, final String coApplicant,
		final YearMonth applicationMonth, final String fromDate, final String toDate, final boolean lastAttempt) {

		final var household = getHouseholdWithApplicant(municipalityId, namespace, errandId);

		final HouseholdBasis basis;
		try {
			basis = readHouseholdBasis(municipalityId, household, fromDate, toDate);
		} catch (final RuntimeException e) {
			if (!lastAttempt) {
				throw e;
			}
			LOG.warn("SSBTEK could not be read and no retries remain - preparing the calculation as a read failure", e);
			prepareCalculationAsReadFailure(municipalityId, namespace, errandId, applicant, coApplicant, applicationMonth);
			return true;
		}

		if (hasReadFailure(basis)) {
			LOG.warn("An income-bearing agency could not answer - skipping the income rules this run");
			prepareCalculationAsReadFailure(municipalityId, namespace, errandId, applicant, coApplicant, applicationMonth);
			return true;
		}

		prepareCalculation(municipalityId, namespace, errandId, applicant, coApplicant, applicationMonth, household, basis);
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

	private HouseholdBasis readHouseholdBasis(final String municipalityId, final HouseholdIdentifiers household, final String fromDate, final String toDate) {
		return new HouseholdBasis(
			financialAidIntegration.getFinancialAidBasis(municipalityId, household.getApplicantPersonId(), fromDate, toDate),
			readCoApplicantBasis(municipalityId, household, fromDate, toDate),
			readChildBases(municipalityId, household, fromDate, toDate));
	}

	/** A household without a co-applicant has an empty basis for one, so the rules find no incomes and no answers. */
	private Map<String, Map<String, Object>> readCoApplicantBasis(final String municipalityId, final HouseholdIdentifiers household, final String fromDate,
		final String toDate) {
		if (!hasText(household.getCoApplicantPersonId())) {
			return Map.of();
		}
		return financialAidIntegration.getFinancialAidBasis(municipalityId, household.getCoApplicantPersonId(), fromDate, toDate);
	}

	/**
	 * A child's incomes go through the same rules as the adults'. care-management transfers them on the applicant's column.
	 */
	private List<ChildBasis> readChildBases(final String municipalityId, final HouseholdIdentifiers household, final String fromDate, final String toDate) {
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

	private boolean hasReadFailure(final HouseholdBasis basis) {
		return basis.streamMemberBases()
			.anyMatch(memberBasis -> SsbtekAvailability.hasReadFailure(jsonMapper.valueToTree(memberBasis)));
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
		final YearMonth applicationMonth, final HouseholdIdentifiers household, final HouseholdBasis basis) {

		final var result = incomeRulesEvaluator.evaluate(collectIncomes(basis), collectAnswers(basis), applicationMonth);
		final var unhandled = collectUnhandledIncomes(result, household);
		final var studiehjalpWarnings = readStudiehjalpWarnings(municipalityId, household, applicationMonth);
		final var changeWarnings = toChangeWarningTexts(result, studiehjalpWarnings);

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

	private static List<AgencyAnswer> collectAnswers(final HouseholdBasis basis) {
		return basis.streamMemberBases()
			.flatMap(memberBasis -> SsbtekIncomeExtractor.extractAnswers(memberBasis).stream())
			.toList();
	}

	private static List<String> collectUnhandledIncomes(final IncomeRulesResult result, final HouseholdIdentifiers household) {
		final var unhandled = new ArrayList<String>();
		unhandled.addAll(toFlaggedIncomeTexts(result));
		unhandled.addAll(toUnverifiableAnswerTexts(result));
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

	/**
	 * Studiehjälp is a youth's income, so the seasonal rule runs for every child as well as the applicant. It needs a wider
	 * SSBTEK window than the rest and reads nothing in the other eleven months.
	 */
	private List<String> readStudiehjalpWarnings(final String municipalityId, final HouseholdIdentifiers household, final YearMonth applicationMonth) {
		if (!StudiehjalpSeptemberRule.appliesTo(applicationMonth)) {
			return List.of();
		}
		return concat(Stream.of(household.getApplicantPersonId()), streamReadableChildren(household).map(HouseholdChild::getPersonId))
			.map(personalNumber -> readStudiehjalpWarning(municipalityId, personalNumber, applicationMonth))
			.flatMap(Optional::stream)
			.distinct()
			.toList();
	}

	/** A failure is swallowed: the rule is an extra check on a calculation that is otherwise complete. */
	private Optional<String> readStudiehjalpWarning(final String municipalityId, final String personalNumber, final YearMonth applicationMonth) {
		try {
			final var from = StudiehjalpSeptemberRule.toFirstMonthToRead(applicationMonth).atDay(1);
			final var wider = financialAidIntegration.getFinancialAidBasis(municipalityId, personalNumber, from.toString(), applicationMonth.atEndOfMonth().toString());
			final var warning = StudiehjalpSeptemberRule.findWarning(applicationMonth, SsbtekIncomeExtractor.extractIncomes(wider, ApplicantRole.APPLICANT));

			LOG.info("Studiehjälp september rule evaluated (warning: {})", warning.isPresent());
			return warning;
		} catch (final RuntimeException e) {
			LOG.warn("Could not read the wider SSBTEK window for the studiehjälp september rule - skipping it this run", e);
			return Optional.empty();
		}
	}

	private static List<String> toChangeWarningTexts(final IncomeRulesResult result, final List<String> studiehjalpWarnings) {
		return concat(result.changeWarnings().stream().map(IncomeBasisService::toChangeWarningText), studiehjalpWarnings.stream()).toList();
	}

	/**
	 * The change in percent, or the two sums when there is nothing to take a percentage of, then the table's warning text.
	 */
	private static String toChangeWarningText(final ChangeWarning warning) {
		final var change = warning.benefit() + ": " + ofNullable(warning.changePercent())
			.map(percent -> percent + "%")
			.orElseGet(() -> warning.comparisonSum() + " kr → " + warning.controlSum() + " kr");
		if (hasText(warning.rule())) {
			return change + " – " + warning.rule();
		}
		return change;
	}

	private record ChildBasis(String partyId, Map<String, Map<String, Object>> basis) {}

	private record HouseholdBasis(Map<String, Map<String, Object>> applicantBasis, Map<String, Map<String, Object>> coApplicantBasis, List<ChildBasis> childBases) {

		Stream<Map<String, Map<String, Object>>> streamMemberBases() {
			return concat(Stream.of(applicantBasis, coApplicantBasis), childBases.stream().map(ChildBasis::basis));
		}
	}
}
