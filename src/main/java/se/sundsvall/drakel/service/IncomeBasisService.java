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
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.financialaid.FinancialAidIntegration;
import se.sundsvall.drakel.service.incomerules.ApplicantRole;
import se.sundsvall.drakel.service.incomerules.ChangeWarning;
import se.sundsvall.drakel.service.incomerules.ClassifiedAgencyAnswer;
import se.sundsvall.drakel.service.incomerules.IncomeRulesEvaluator;
import se.sundsvall.drakel.service.incomerules.SsbtekAvailability;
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
	static final String UNREADABLE_CHILDREN = "SSBTEK kunde inte läsas för %d barn i hushållet – personnummer saknas, kontrollera barnens inkomster för hand";
	private static final String NO_APPLICANT_IDENTITY = "No personal number could be resolved for the applicant on errand %s";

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
	 * Returns whether SSBTEK could not be read, which the process's daily loop branches on. A read that fails is thrown
	 * to be retried; only on the last attempt is it reported as a read failure, so a short outage does not stop the rules.
	 */
	public boolean prepareIncomeBasis(final String municipalityId, final String namespace, final String errandId, final String applicant, final String coApplicant,
		final YearMonth applicationMonth, final String fromDate, final String toDate, final boolean lastAttempt) {

		final var household = getHousehold(municipalityId, namespace, errandId);

		final Map<String, Map<String, Object>> applicantBasis;
		final Map<String, Map<String, Object>> coApplicantBasis;
		final List<ChildBasis> childBases;
		try {
			applicantBasis = financialAidIntegration.getFinancialAidBasis(municipalityId, household.getApplicantPersonId(), fromDate, toDate);
			coApplicantBasis = financialAidIntegration.getFinancialAidBasis(municipalityId, household.getCoApplicantPersonId(), fromDate, toDate);
			childBases = readChildBases(municipalityId, household, fromDate, toDate);
		} catch (final RuntimeException e) {
			if (!lastAttempt) {
				throw e;
			}
			LOG.warn("SSBTEK could not be read and no retries remain - preparing the calculation as a read failure", e);
			return reportReadFailure(municipalityId, namespace, errandId, applicant, coApplicant, applicationMonth);
		}

		if (hasReadFailure(applicantBasis) || hasReadFailure(coApplicantBasis) || childBases.stream().anyMatch(child -> hasReadFailure(child.basis()))) {
			LOG.warn("An income-bearing agency could not answer - skipping the income rules this run");
			return reportReadFailure(municipalityId, namespace, errandId, applicant, coApplicant, applicationMonth);
		}

		prepareFromBasis(municipalityId, namespace, errandId, applicant, coApplicant, applicationMonth, new HouseholdBasis(applicantBasis, coApplicantBasis, childBases), household);
		return false;
	}

	/**
	 * The household's personal numbers, read per run rather than carried in the process. An applicant without one cannot
	 * be looked up in SSBTEK; that is a fault on the errand, not an outage, so it fails rather than reading as one.
	 */
	private HouseholdIdentifiers getHousehold(final String municipalityId, final String namespace, final String errandId) {
		final var household = careManagementIntegration.getHouseholdIdentifiers(municipalityId, namespace, errandId);
		if (!hasText(household.getApplicantPersonId())) {
			throw new IllegalStateException(NO_APPLICANT_IDENTITY.formatted(errandId));
		}
		return household;
	}

	/**
	 * A child's incomes go through the same rules as the adults'. care-management transfers them on the applicant's column.
	 */
	private List<ChildBasis> readChildBases(final String municipalityId, final HouseholdIdentifiers household, final String fromDate, final String toDate) {
		return findReadableChildren(household)
			.map(child -> new ChildBasis(child.getPartyId(), financialAidIntegration.getFinancialAidBasis(municipalityId, child.getPersonId(), fromDate, toDate)))
			.toList();
	}

	private static Stream<HouseholdChild> findReadableChildren(final HouseholdIdentifiers household) {
		return ofNullable(household.getChildren()).orElseGet(List::of).stream()
			.filter(child -> hasText(child.getPartyId()) && hasText(child.getPersonId()));
	}

	/** A child care-management names without a personal number has not been read, and the caseworker must know it. */
	private static long countUnreadableChildren(final HouseholdIdentifiers household) {
		return ofNullable(household.getChildren()).orElseGet(List::of).stream()
			.filter(child -> hasText(child.getPartyId()) && !hasText(child.getPersonId()))
			.count();
	}

	private void prepareFromBasis(final String municipalityId, final String namespace, final String errandId, final String applicant, final String coApplicant,
		final YearMonth applicationMonth, final HouseholdBasis basis, final HouseholdIdentifiers household) {

		final var incomes = new ArrayList<>(SsbtekIncomeExtractor.extract(basis.applicantBasis(), ApplicantRole.APPLICANT));
		final var answers = new ArrayList<>(SsbtekIncomeExtractor.extractAnswers(basis.applicantBasis()));
		if (!basis.coApplicantBasis().isEmpty()) {
			incomes.addAll(SsbtekIncomeExtractor.extract(basis.coApplicantBasis(), ApplicantRole.CO_APPLICANT));
			answers.addAll(SsbtekIncomeExtractor.extractAnswers(basis.coApplicantBasis()));
		}
		basis.childBases().stream().filter(child -> !child.basis().isEmpty()).forEach(child -> {
			SsbtekIncomeExtractor.extract(child.basis(), ApplicantRole.CHILD).stream()
				.map(income -> income.asChild(child.partyId()))
				.forEach(incomes::add);
			answers.addAll(SsbtekIncomeExtractor.extractAnswers(child.basis()));
		});

		final var result = incomeRulesEvaluator.evaluate(incomes, answers, applicationMonth);

		// An organisation whose answer could not be verified is an unhandled item for the caseworker, never an absence of
		// income: SSBTEK answering "I cannot say" must not read as "this person has nothing".
		final var unverifiable = result.answers().stream()
			.filter(ClassifiedAgencyAnswer::isUnverifiable)
			.map(IncomeBasisService::toUnverifiableAnswerText)
			.distinct()
			.toList();
		final var unreadable = countUnreadableChildren(household);
		final var unhandled = concat(concat(
			result.classified().stream()
				.filter(classified -> classified.warning() || OFF_LIST_ACTION.equals(classified.action()))
				.map(classified -> classified.income().benefit() + " (" + classified.action() + ")"),
			unverifiable.stream()),
			Stream.of(UNREADABLE_CHILDREN.formatted(unreadable)).filter(text -> unreadable > 0))
			.distinct()
			.toList();

		final var changeWarnings = new ArrayList<>(result.changeWarnings().stream()
			.map(IncomeBasisService::toChangeWarningText)
			.toList());
		// Studiehjälp is a youth's income, so the seasonal rule runs for every child as well as the applicant.
		concat(Stream.of(household.getApplicantPersonId()), findReadableChildren(household).map(HouseholdChild::getPersonId))
			.map(personalNumber -> findStudiehjalpWarning(municipalityId, personalNumber, applicationMonth))
			.flatMap(Optional::stream)
			.distinct()
			.forEach(changeWarnings::add);

		careManagementIntegration.prepareCalculation(municipalityId, namespace, toCalculationRequest(errandId, applicationMonth, applicant, coApplicant)
			.classifiedIncomes(jsonMapper.writeValueAsString(result.classified()))
			.unhandledIncomes(unhandled)
			.changeWarnings(List.copyOf(changeWarnings))
			.ssbtekError(false)
			.dayCheckBasis(toDayCheckBasis(SsbtekIncomeExtractor.extractDayCheckFacts(basis.applicantBasis()))));

		LOG.info("Income basis prepared ({} children read, {} transferable incomes, {} unhandled, {} change warnings)",
			basis.childBases().size(), result.classified().size(), unhandled.size(), changeWarnings.size());
	}

	private boolean reportReadFailure(final String municipalityId, final String namespace, final String errandId, final String applicant, final String coApplicant,
		final YearMonth applicationMonth) {

		careManagementIntegration.prepareCalculation(municipalityId, namespace, toCalculationRequest(errandId, applicationMonth, applicant, coApplicant)
			.classifiedIncomes(NO_CLASSIFIED_INCOMES)
			.unhandledIncomes(List.of())
			.changeWarnings(List.of())
			.ssbtekError(true));
		return true;
	}

	/**
	 * The seasonal studiehjälp rule needs a wider SSBTEK window than the rest and reads nothing in the other eleven months.
	 * A failure is swallowed: the rule is an extra check on a calculation that is otherwise complete.
	 */
	private Optional<String> findStudiehjalpWarning(final String municipalityId, final String personalNumber, final YearMonth applicationMonth) {
		if (!StudiehjalpSeptemberRule.appliesTo(applicationMonth)) {
			return Optional.empty();
		}
		try {
			final var from = StudiehjalpSeptemberRule.findFirstMonthToRead(applicationMonth).atDay(1);
			final var wider = financialAidIntegration.getFinancialAidBasis(municipalityId, personalNumber, from.toString(), applicationMonth.atEndOfMonth().toString());
			final var warning = StudiehjalpSeptemberRule.evaluate(applicationMonth, SsbtekIncomeExtractor.extract(wider, ApplicantRole.APPLICANT));

			LOG.info("Studiehjälp september rule evaluated (warning: {})", warning.isPresent());
			return warning;
		} catch (final RuntimeException e) {
			LOG.warn("Could not read the wider SSBTEK window for the studiehjälp september rule - skipping it this run", e);
			return Optional.empty();
		}
	}

	private boolean hasReadFailure(final Map<String, Map<String, Object>> basis) {
		if (basis.isEmpty()) {
			return false;
		}
		return SsbtekAvailability.hasReadFailure(jsonMapper.valueToTree(basis));
	}

	/**
	 * The change in percent, or the two sums when there is nothing to take a percentage of, then the table's warning text.
	 */
	private static String toChangeWarningText(final ChangeWarning warning) {
		final var change = warning.benefit() + ": " + toChangeText(warning);
		if (hasText(warning.rule())) {
			return change + " – " + warning.rule();
		}
		return change;
	}

	private static String toChangeText(final ChangeWarning warning) {
		if (warning.changePercent() == null) {
			return warning.comparisonSum() + " kr → " + warning.controlSum() + " kr";
		}
		return warning.changePercent() + "%";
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

	private record ChildBasis(String partyId, Map<String, Map<String, Object>> basis) {}

	private record HouseholdBasis(Map<String, Map<String, Object>> applicantBasis, Map<String, Map<String, Object>> coApplicantBasis, List<ChildBasis> childBases) {}
}
