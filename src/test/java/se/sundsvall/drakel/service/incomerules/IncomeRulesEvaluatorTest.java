package se.sundsvall.drakel.service.incomerules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.service.incomerules.ApplicantRole.APPLICANT;
import static se.sundsvall.drakel.service.incomerules.ApplicantRole.CO_APPLICANT;
import static se.sundsvall.drakel.service.incomerules.IncomeRulesEvaluator.INCOME_ALLOW_LIST_DECISION_KEY;

@ExtendWith(MockitoExtension.class)
class IncomeRulesEvaluatorTest {

	@Mock
	private OperatonIntegration operatonIntegrationMock;

	@InjectMocks
	private IncomeRulesEvaluator evaluator;

	private void stubDecision(final String key, final Map<String, Object> resultRow) {
		when(operatonIntegrationMock.evaluateDecision(eq(key), anyMap())).thenReturn(List.of(resultRow));
	}

	private static SsbtekIncome createIncome(final String benefit, final String period, final String amount) {
		return new SsbtekIncome(benefit, null, null, new BigDecimal(amount), LocalDate.parse(period), APPLICANT);
	}

	/** An income that carries both a payment date and a covered period, so the two can disagree. */
	private static SsbtekIncome createIncomeForPeriod(final String benefit, final String paidOn, final String from, final String to, final String amount) {
		return new SsbtekIncome(benefit, null, null, new BigDecimal(amount), LocalDate.parse(paidOn),
			LocalDate.parse(from), LocalDate.parse(to), null, APPLICANT);
	}

	@Test
	void attributesAnIncomeToTheDayItWasPaidRatherThanThePeriodItCovers() {
		// The payment date decides: paid 2 October for September, so it is October's money and falls outside both rule
		// periods for an October application.
		final var result = evaluator.evaluate(
			List.of(createIncomeForPeriod("Bostadsbidrag", "2026-10-02", "2026-09-01", "2026-09-30", "4500")),
			YearMonth.of(2026, Month.OCTOBER));

		assertThat(result.classified()).isEmpty();
	}

	@Test
	void countsAPaymentMadeInTheControlPeriodThereEvenWhenItCoversAnotherMonth() {
		stubDecision(INCOME_ALLOW_LIST_DECISION_KEY, Map.of("atgard", "TA_MED", "normberakning", "Bostadsbidrag", "varning", false, "regel", "Ta med"));

		// paid 28 September (the control period for an October application) but covering October - the payment
		// date wins, so it is transferred.
		final var result = evaluator.evaluate(
			List.of(createIncomeForPeriod("Bostadsbidrag", "2026-09-28", "2026-10-01", "2026-10-31", "4500")),
			YearMonth.of(2026, Month.OCTOBER));

		assertThat(result.classified()).hasSize(1);
		assertThat(result.classified().getFirst().income().benefit()).isEqualTo("Bostadsbidrag");
	}

	@Test
	void carriesTheActionAndCalculationOfTheAllowList() {
		stubDecision(INCOME_ALLOW_LIST_DECISION_KEY, Map.of("atgard", "TA_MED_KVITTNING", "normberakning", "Bostadsbidrag", "varning", false, "regel", "Ta med kvittning"));

		final var result = evaluator.evaluate(List.of(
			createIncome("Bostadsbidrag", "2026-05-15", "1850")),
			YearMonth.of(2026, Month.JUNE));

		assertThat(result.classified()).singleElement().satisfies(classified -> {
			assertThat(classified.action()).isEqualTo("TA_MED_KVITTNING");
			assertThat(classified.calculation()).isEqualTo("Bostadsbidrag");
		});
	}

	@Test
	void transfersOnlyTheControlPeriodIncomeOfABenefitPaidInBothPeriods() {
		stubDecision(INCOME_ALLOW_LIST_DECISION_KEY, Map.of("atgard", "TA_MED", "normberakning", "Bostadsbidrag", "varning", false, "regel", "Ta med"));

		final var result = evaluator.evaluate(List.of(
			createIncome("Bostadsbidrag", "2026-05-15", "1850"),
			createIncome("Bostadsbidrag", "2026-04-15", "2400")),
			YearMonth.of(2026, Month.JUNE));

		assertThat(result.classified()).singleElement().satisfies(classified -> {
			assertThat(classified.income().netAmount()).isEqualByComparingTo("1850");
			assertThat(classified.fromComparisonPeriod()).isFalse();
		});
	}

	@Test
	void marksWhichIncomesCameFromTheComparisonPeriod() {
		stubDecision(INCOME_ALLOW_LIST_DECISION_KEY, Map.of("atgard", "TA_MED", "normberakning", "Bostadsbidrag", "varning", false, "regel", "Ta med"));

		// application month June → control May, comparison April. Underhållsstöd only exists in April.
		final var result = evaluator.evaluate(List.of(
			createIncome("Bostadsbidrag", "2026-05-15", "1850"),
			createIncome("Underhållsstöd", "2026-04-20", "1673")),
			YearMonth.of(2026, Month.JUNE));

		assertThat(result.classified()).hasSize(2);
		final var control = result.classified().stream().filter(c -> "Bostadsbidrag".equals(c.income().benefit())).findFirst().orElseThrow();
		final var fallback = result.classified().stream().filter(c -> "Underhållsstöd".equals(c.income().benefit())).findFirst().orElseThrow();
		assertThat(control.fromComparisonPeriod()).isFalse();
		// caremanagement decides whether this one was already taken last month; the engine only says where it came from
		assertThat(fallback.fromComparisonPeriod()).isTrue();
	}

	/** The applicant's control period income does not hide the co-applicant's comparison period income of the benefit. */
	@Test
	void fallsBackOnTheComparisonPeriodPerPerson() {
		stubDecision(INCOME_ALLOW_LIST_DECISION_KEY, Map.of("atgard", "TA_MED", "normberakning", "Sjukpenning", "varning", false, "regel", "Ta med"));

		final var result = evaluator.evaluate(List.of(
			createIncome("Sjukpenning", "2026-05-15", "5000"),
			new SsbtekIncome("Sjukpenning", null, null, new BigDecimal("4200"), LocalDate.parse("2026-04-15"), CO_APPLICANT)),
			YearMonth.of(2026, Month.JUNE));

		assertThat(result.classified())
			.extracting(classified -> classified.income().role(), ClassifiedIncome::fromComparisonPeriod)
			.containsExactlyInAnyOrder(tuple(APPLICANT, false), tuple(CO_APPLICANT, true));
	}

	/** Two children are two persons, told apart by their party ids. */
	@Test
	void fallsBackOnTheComparisonPeriodPerChild() {
		stubDecision(INCOME_ALLOW_LIST_DECISION_KEY, Map.of("atgard", "TA_MED", "normberakning", "Studiehjälp", "varning", false, "regel", "Ta med"));

		final var result = evaluator.evaluate(List.of(
			createIncome("Studiehjälp", "2026-05-15", "1250").toChild("child-1"),
			createIncome("Studiehjälp", "2026-04-15", "1250").toChild("child-1"),
			createIncome("Studiehjälp", "2026-04-15", "1250").toChild("child-2")),
			YearMonth.of(2026, Month.JUNE));

		assertThat(result.classified())
			.extracting(classified -> classified.income().partyId(), ClassifiedIncome::fromComparisonPeriod)
			.containsExactlyInAnyOrder(tuple("child-1", false), tuple("child-2", true));
	}

	@Test
	void returnsAnEmptyResultForNullIncomes() {
		final var result = evaluator.evaluate(null, YearMonth.of(2026, Month.JUNE));

		assertThat(result.classified()).isEmpty();
	}

	@Test
	void passesTheNetAmountToTheAllowListSoTheAmountOnlyRulesCanFire() {
		stubDecision(INCOME_ALLOW_LIST_DECISION_KEY, Map.of("atgard", "EJ_TA_MED", "normberakning", "-", "varning", false, "regel", "Extratillägg"));
		final var variables = ArgumentCaptor.forClass(Map.class);

		evaluator.evaluate(List.of(createIncome("Studiehjalp", "2026-05-15", "855")), YearMonth.of(2026, Month.JUNE));

		verify(operatonIntegrationMock, atLeastOnce()).evaluateDecision(eq(INCOME_ALLOW_LIST_DECISION_KEY), variables.capture());
		assertThat(variables.getAllValues()).anySatisfy(vars -> assertThat(vars)
			.containsEntry("forman", "Studiehjalp")
			.containsEntry("belopp", new BigDecimal("855")));
	}

	@Test
	void sendsANullAmountRatherThanOmittingItWhenSsbtekReportedNoSum() {
		stubDecision(INCOME_ALLOW_LIST_DECISION_KEY, Map.of("atgard", "TA_MED", "normberakning", "Barnbidrag", "varning", false, "regel", "Ta med"));
		final var variables = ArgumentCaptor.forClass(Map.class);

		evaluator.evaluate(List.of(new SsbtekIncome("Allmänt barnbidrag", null, null, null, LocalDate.parse("2026-05-15"), APPLICANT)),
			YearMonth.of(2026, Month.JUNE));

		verify(operatonIntegrationMock, atLeastOnce()).evaluateDecision(eq(INCOME_ALLOW_LIST_DECISION_KEY), variables.capture());
		// the input is sent as an explicit null, not left out of the variables
		assertThat(variables.getAllValues()).anySatisfy(vars -> assertThat(vars).containsEntry("belopp", null));
	}
}
