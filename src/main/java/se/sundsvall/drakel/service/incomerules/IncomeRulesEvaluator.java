package se.sundsvall.drakel.service.incomerules;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.reducing;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static java.util.stream.Stream.concat;

/**
 * Control period incomes are transferred, and a comparison period income only when its benefit has none in the control
 * period. Classification and thresholds come from DMN tables, so verksamheten can change them without a release.
 */
@Component
public class IncomeRulesEvaluator {

	private static final Logger LOG = LoggerFactory.getLogger(IncomeRulesEvaluator.class);

	static final String INCOME_ALLOW_LIST_DECISION_KEY = "Decision_inkomstRalista";
	static final String INCOME_THRESHOLD_DECISION_KEY = "Decision_inkomstTroskel";
	static final String ANSWER_QUALITY_DECISION_KEY = "Decision_ssbtekSvarKvalitet";

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final BigDecimal DEFAULT_THRESHOLD_PERCENT = BigDecimal.valueOf(12);

	private static final String REGEL = "regel";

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

		final var transferable = selectTransferable(present, periods);
		final var classified = concat(
			transferable.controlPeriod().stream().map(income -> classify(income, false)),
			transferable.comparisonPeriodFallback().stream().map(income -> classify(income, true)))
			.toList();

		return new IncomeRulesResult(classified, detectChanges(present, periods), classifyAnswers(answers));
	}

	/** A table that is missing or returns nothing degrades the answer to unverifiable, never to answered. */
	private List<ClassifiedAgencyAnswer> classifyAnswers(final List<AgencyAnswer> answers) {
		return ofNullable(answers).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.map(this::classifyAnswer)
			.toList();
	}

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
		final var quality = ofNullable(toText(row.get("kvalitet")))
			.filter(text -> !text.isBlank())
			.orElse(ClassifiedAgencyAnswer.QUALITY_UNVERIFIABLE);
		final var rule = ofNullable(toText(row.get(REGEL)))
			.filter(text -> !text.isBlank())
			.orElse(null);
		return new ClassifiedAgencyAnswer(answer, quality, rule);
	}

	/** Kept apart so caremanagement can filter the fallbacks against the previous month. */
	private record Transferable(List<SsbtekIncome> controlPeriod, List<SsbtekIncome> comparisonPeriodFallback) {}

	private static Transferable selectTransferable(final List<SsbtekIncome> present, final SsbtekPeriods periods) {
		final var controlPeriodIncomes = present.stream().filter(income -> periods.isInControlPeriod(income.attributionDate())).toList();
		final var controlPeriodBenefits = collectBenefits(controlPeriodIncomes);
		final var comparisonPeriodFallbackIncomes = present.stream()
			.filter(income -> periods.isInComparisonPeriod(income.attributionDate()))
			.filter(income -> !controlPeriodBenefits.contains(normalize(income.benefit())))
			.toList();
		return new Transferable(controlPeriodIncomes, comparisonPeriodFallbackIncomes);
	}

	/** By presence, not by sum: a benefit SSBTEK reported without an amount was still reported. */
	private static Set<String> collectBenefits(final List<SsbtekIncome> incomes) {
		return incomes.stream().map(income -> normalize(income.benefit())).collect(toSet());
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
			Boolean.TRUE.equals(row.get("varning")), toText(row.get(REGEL)), fromComparisonPeriod);
	}

	/**
	 * A benefit new this month has a comparison sum of 0, so only an exact threshold warns about it: there is no
	 * percentage of 0. A vanished one is left out: caremanagement warns about it from the {@code jamforelseperiod} flag,
	 * and a second row here would read as a measured -100 %.
	 */
	private List<ChangeWarning> detectChanges(final List<SsbtekIncome> present, final SsbtekPeriods periods) {
		final var controlPeriodIncomes = present.stream().filter(income -> periods.isInControlPeriod(income.attributionDate())).toList();
		final var comparisonPeriodIncomes = present.stream().filter(income -> periods.isInComparisonPeriod(income.attributionDate())).toList();
		final var controlPeriodBenefits = collectBenefits(controlPeriodIncomes);
		final var controlSums = sumByBenefit(controlPeriodIncomes);
		final var comparisonSums = sumByBenefit(comparisonPeriodIncomes);
		final var displayNames = collectDisplayNames(concat(comparisonPeriodIncomes.stream(), controlPeriodIncomes.stream()).toList());

		return concat(comparisonSums.keySet().stream(), controlSums.keySet().stream()).distinct().sorted()
			.filter(controlPeriodBenefits::contains)
			.flatMap(benefit -> findChangeWarning(displayNames.get(benefit),
				comparisonSums.getOrDefault(benefit, BigDecimal.ZERO),
				controlSums.getOrDefault(benefit, BigDecimal.ZERO)).stream())
			.toList();
	}

	private Optional<ChangeWarning> findChangeWarning(final String benefit, final BigDecimal comparisonSum, final BigDecimal controlSum) {
		final var threshold = getThreshold(benefit);
		if (threshold.isNoComparison()) {
			return Optional.empty();
		}
		if (threshold.isExact()) {
			return findExactChangeWarning(benefit, comparisonSum, controlSum, threshold);
		}
		return findPercentChangeWarning(benefit, comparisonSum, controlSum, threshold);
	}

	/** Compares the sums, not the rounded percent: 1250 to 1255 kr rounds to 0 % and would slip past. */
	private static Optional<ChangeWarning> findExactChangeWarning(final String benefit, final BigDecimal comparisonSum,
		final BigDecimal controlSum, final Threshold threshold) {
		if (controlSum.compareTo(comparisonSum) == 0) {
			return Optional.empty();
		}
		return Optional.of(new ChangeWarning(benefit, calculateChangePercentOrNull(comparisonSum, controlSum), comparisonSum, controlSum, threshold.rule()));
	}

	private static Optional<ChangeWarning> findPercentChangeWarning(final String benefit, final BigDecimal comparisonSum,
		final BigDecimal controlSum, final Threshold threshold) {
		if (comparisonSum.signum() == 0) {
			return Optional.empty();
		}
		final var changePercent = calculateChangePercent(comparisonSum, controlSum);
		if (changePercent.abs().compareTo(threshold.percent()) <= 0) {
			return Optional.empty();
		}
		return Optional.of(new ChangeWarning(benefit, changePercent, comparisonSum, controlSum, threshold.rule()));
	}

	private static BigDecimal calculateChangePercentOrNull(final BigDecimal comparisonSum, final BigDecimal controlSum) {
		if (comparisonSum.signum() == 0) {
			return null;
		}
		return calculateChangePercent(comparisonSum, controlSum);
	}

	private static BigDecimal calculateChangePercent(final BigDecimal comparisonSum, final BigDecimal controlSum) {
		return controlSum.subtract(comparisonSum).multiply(HUNDRED).divide(comparisonSum.abs(), 0, RoundingMode.HALF_UP);
	}

	private record Threshold(BigDecimal percent, String rule) {

		boolean isExact() {
			return percent.signum() == 0;
		}

		/** A negative threshold turns the comparison off for the benefit (verksamheten 2026-09-21). */
		boolean isNoComparison() {
			return percent.signum() < 0;
		}
	}

	private Threshold getThreshold(final String benefit) {
		final var row = evaluateFirstRow(INCOME_THRESHOLD_DECISION_KEY, Map.of("forman", nullToEmpty(benefit)));
		final var percent = ofNullable(row.get("troskelProcent"))
			.map(value -> new BigDecimal(value.toString()))
			.orElse(DEFAULT_THRESHOLD_PERCENT);
		// regel is absent in tables published before 2026-09-17 - the warning then carries no verksamhetstext
		return new Threshold(percent, toText(row.get(REGEL)));
	}

	private Map<String, Object> evaluateFirstRow(final String decisionKey, final Map<String, Object> variables) {
		final var rows = operatonIntegration.evaluateDecision(decisionKey, variables);
		if (rows.isEmpty()) {
			return Map.of();
		}
		return rows.getFirst();
	}

	private static Map<String, BigDecimal> sumByBenefit(final List<SsbtekIncome> incomes) {
		return incomes.stream()
			.filter(income -> income.netAmount() != null)
			.collect(groupingBy(income -> normalize(income.benefit()),
				mapping(SsbtekIncome::netAmount, reducing(BigDecimal.ZERO, BigDecimal::add))));
	}

	private static Map<String, String> collectDisplayNames(final List<SsbtekIncome> incomes) {
		return incomes.stream().collect(toMap(income -> normalize(income.benefit()),
			income -> nullToEmpty(income.benefit()), (first, second) -> first));
	}

	private static String normalize(final String value) {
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
}
