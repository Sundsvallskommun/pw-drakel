package se.sundsvall.drakel.service.incomerules;

import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;

import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.toSet;
import static java.util.stream.Stream.concat;

/**
 * Control period incomes are transferred, and a comparison period income only when its benefit has none in the control
 * period. Classification comes from DMN tables, so verksamheten can change it without a release.
 */
@Component
public class IncomeRulesEvaluator {

	private static final Logger LOG = LoggerFactory.getLogger(IncomeRulesEvaluator.class);

	static final String INCOME_ALLOW_LIST_DECISION_KEY = "Decision_inkomstRalista";
	static final String ANSWER_QUALITY_DECISION_KEY = "Decision_ssbtekSvarKvalitet";

	private static final String OUTPUT_RULE = "regel";

	private final OperatonIntegration operatonIntegration;

	public IncomeRulesEvaluator(final OperatonIntegration operatonIntegration) {
		this.operatonIntegration = operatonIntegration;
	}

	public IncomeRulesResult evaluate(final List<SsbtekIncome> incomes, final YearMonth applicationMonth) {
		return evaluate(incomes, List.of(), applicationMonth);
	}

	public IncomeRulesResult evaluate(final List<SsbtekIncome> incomes, final List<AgencyAnswer> answers,
		final YearMonth applicationMonth) {
		final var present = ofNullable(incomes).orElseGet(List::of).stream().filter(Objects::nonNull).toList();
		final var periods = SsbtekPeriods.forApplicationMonth(applicationMonth);

		final var controlPeriodIncomes = present.stream().filter(income -> periods.isInControlPeriod(income.getAttributionDate())).toList();
		final var comparisonPeriodIncomes = present.stream().filter(income -> periods.isInComparisonPeriod(income.getAttributionDate())).toList();
		final var controlPeriodBenefits = collectBenefits(controlPeriodIncomes);

		final var classified = concat(
			controlPeriodIncomes.stream().map(income -> classify(income, false)),
			selectComparisonPeriodFallbacks(comparisonPeriodIncomes, controlPeriodBenefits).stream().map(income -> classify(income, true)))
			.toList();

		return new IncomeRulesResult(classified, classifyAnswers(answers));
	}

	private List<ClassifiedAgencyAnswer> classifyAnswers(final List<AgencyAnswer> answers) {
		return ofNullable(answers).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.map(this::classifyAnswer)
			.toList();
	}

	/**
	 * A decision that is missing, fails to evaluate or returns no quality degrades the answer to unverifiable, never to
	 * answered.
	 */
	private ClassifiedAgencyAnswer classifyAnswer(final AgencyAnswer answer) {
		final Map<String, Object> row;
		try {
			row = evaluateFirstRow(ANSWER_QUALITY_DECISION_KEY, Map.of(
				"status", nullToEmpty(answer.status()),
				"ansokningsuppgiftFinns", answer.applicationInfoPresent(),
				"utbetalningarFinns", answer.paymentsPresent()));
		} catch (final RuntimeException e) {
			LOG.warn("Could not evaluate {} for {} ({}) - treating the answer as unverifiable: {}",
				ANSWER_QUALITY_DECISION_KEY, answer.organisation(), answer.agency(), e.getMessage());
			return new ClassifiedAgencyAnswer(answer, ClassifiedAgencyAnswer.QUALITY_UNVERIFIABLE,
				"Regelverket för svarskvalitet kunde inte utvärderas");
		}
		final var quality = findText(row, "kvalitet").orElse(ClassifiedAgencyAnswer.QUALITY_UNVERIFIABLE);
		final var rule = findText(row, OUTPUT_RULE).orElse(null);
		return new ClassifiedAgencyAnswer(answer, quality, rule);
	}

	private static Optional<String> findText(final Map<String, Object> row, final String key) {
		return ofNullable(toText(row.get(key)))
			.filter(text -> !text.isBlank());
	}

	private static List<SsbtekIncome> selectComparisonPeriodFallbacks(final List<SsbtekIncome> comparisonPeriodIncomes, final Set<PersonBenefit> controlPeriodBenefits) {
		return comparisonPeriodIncomes.stream()
			.filter(income -> !controlPeriodBenefits.contains(toPersonBenefit(income)))
			.toList();
	}

	/**
	 * By presence, not by sum: a benefit SSBTEK reported without an amount was still reported. Per person, so one member's
	 * control period income does not hide another member's comparison period income of the same benefit.
	 */
	private static Set<PersonBenefit> collectBenefits(final List<SsbtekIncome> incomes) {
		return incomes.stream().map(IncomeRulesEvaluator::toPersonBenefit).collect(toSet());
	}

	private static PersonBenefit toPersonBenefit(final SsbtekIncome income) {
		return new PersonBenefit(income.role(), income.partyId(), toBenefitKey(income.benefit()));
	}

	/**
	 * {@code belopp} is passed because extratillägg is studiehjälp recognisable only by its amount (verksamheten
	 * 2026-09-21).
	 */
	private ClassifiedIncome classify(final SsbtekIncome income, final boolean fromComparisonPeriod) {
		final var variables = new HashMap<String, Object>();
		variables.put("forman", nullToEmpty(income.benefit()));
		variables.put("delforman", nullToEmpty(income.subBenefit()));
		variables.put("beloppstyp", nullToEmpty(income.amountType()));
		variables.put("belopp", income.netAmount());
		final var row = evaluateFirstRow(INCOME_ALLOW_LIST_DECISION_KEY, variables);
		return new ClassifiedIncome(income, toText(row.get("atgard")), toText(row.get("normberakning")),
			Boolean.TRUE.equals(row.get("varning")), toText(row.get(OUTPUT_RULE)), fromComparisonPeriod);
	}

	private Map<String, Object> evaluateFirstRow(final String decisionKey, final Map<String, Object> variables) {
		final var rows = operatonIntegration.evaluateDecision(decisionKey, variables);
		if (rows.isEmpty()) {
			return Map.of();
		}
		return rows.getFirst();
	}

	private static String toBenefitKey(final String value) {
		if (value == null) {
			return "";
		}
		return value.trim().toLowerCase();
	}

	private static String nullToEmpty(final String value) {
		if (value == null) {
			return "";
		}
		return value;
	}

	private static String toText(final Object value) {
		if (value == null) {
			return null;
		}
		return value.toString();
	}

	private record PersonBenefit(ApplicantRole role, String partyId, String benefit) {}
}
