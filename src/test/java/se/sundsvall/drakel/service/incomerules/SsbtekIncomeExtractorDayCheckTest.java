package se.sundsvall.drakel.service.incomerules;

import generated.se.sundsvall.financialaid.FinancialAidResponse;
import java.time.LocalDate;
import java.time.Month;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The AF/FK facts behind caremanagement's dagersättning day check. What matters most is the tri-state: an agency that
 * was not read must come out {@code null}, never as "answered with nothing" - the latter can open the gate and raise a
 * warning on data we never had.
 */
class SsbtekIncomeExtractorDayCheckTest {

	private static Map<String, Object> createAfBasis(final Object decisions) {
		return Map.of("Svar", Map.of("Schemaversion", "4.0", "BeslutInfo", Map.of("EkonomiskaBeslut", Map.of("Beslut", decisions))));
	}

	private static Map<String, Object> createFkBasis(final Object programDays) {
		return Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of(), "programjobdagar", programDays));
	}

	@Test
	void readsTheDecisionPeriodsAndTheConsumedDays() {
		final var facts = SsbtekIncomeExtractor.extractDayCheckFacts(new FinancialAidResponse()
			.af(createAfBasis(List.of(
				Map.of("ErsattningTyp", "AKT", "BeslutFrom", "2026-08-01+02:00", "BeslutTom", "2026-12-31+01:00"),
				Map.of("ErsattningTyp", "AKT", "BeslutFrom", "2027-01-01"))))
			.fk(createFkBasis(List.of(
				Map.of("antalForbrukade", 212, "harForbrukatMaxAntal", false),
				Map.of("antalForbrukade", 300, "harForbrukatMaxAntal", false)))));

		assertThat(facts.economicDecisionPeriods()).containsExactly(
			new DayCheckFacts.DecisionPeriod(LocalDate.of(2026, Month.AUGUST, 1), LocalDate.of(2026, Month.DECEMBER, 31)),
			new DayCheckFacts.DecisionPeriod(LocalDate.of(2027, Month.JANUARY, 1), null));
		assertThat(facts.consumedDays()).isEqualTo(300);
		assertThat(facts.allDaysConsumed()).isFalse();
	}

	@Test
	void readsASingleDecisionAndAStringFlagLikeLists() {
		final var facts = SsbtekIncomeExtractor.extractDayCheckFacts(new FinancialAidResponse()
			.af(createAfBasis(Map.of("BeslutFrom", "2026-08-01", "BeslutTom", "2026-08-31")))
			.fk(createFkBasis(Map.of("antalForbrukade", "450", "harForbrukatMaxAntal", "true"))));

		assertThat(facts.economicDecisionPeriods()).containsExactly(
			new DayCheckFacts.DecisionPeriod(LocalDate.of(2026, Month.AUGUST, 1), LocalDate.of(2026, Month.AUGUST, 31)));
		assertThat(facts.consumedDays()).isEqualTo(450);
		assertThat(facts.allDaysConsumed()).isTrue();
	}

	@Test
	void treatsAnAnswerWithoutDecisionsOrProgramDaysAsAnsweredNotUnread() {
		final var facts = SsbtekIncomeExtractor.extractDayCheckFacts(new FinancialAidResponse()
			.af(Map.of("Svar", Map.of("Schemaversion", "4.0", "Akassetillhorighet", "Test ak")))
			.fk(Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of()))));

		assertThat(facts.economicDecisionPeriods()).isEmpty();
		assertThat(facts.consumedDays()).isNull();
		assertThat(facts.allDaysConsumed()).isFalse();
	}

	/** financial-aid answers an agency that gave no data, an error among them, with an empty object. */
	@Test
	void treatsAnEmptyOrAbsentAgencyOrAnAfBlockWithoutSvarAsUnread() {
		assertThat(SsbtekIncomeExtractor.extractDayCheckFacts(new FinancialAidResponse().af(Map.of()).fk(Map.of()))).isEqualTo(new DayCheckFacts(null, null, null));
		assertThat(SsbtekIncomeExtractor.extractDayCheckFacts(new FinancialAidResponse())).isEqualTo(new DayCheckFacts(null, null, null));
		assertThat(SsbtekIncomeExtractor.extractDayCheckFacts(new FinancialAidResponse().af(Map.of("Other", "x"))).economicDecisionPeriods()).isNull();
		assertThat(SsbtekIncomeExtractor.extractDayCheckFacts(null)).isEqualTo(new DayCheckFacts(null, null, null));
	}

	@Test
	void skipsDecisionsWithoutAnyDateAndUnparsableCounts() {
		final var decisionWithNullDates = new HashMap<String, Object>();
		decisionWithNullDates.put("BeslutFrom", null);
		decisionWithNullDates.put("BeslutTom", null);

		final var facts = SsbtekIncomeExtractor.extractDayCheckFacts(new FinancialAidResponse()
			.af(createAfBasis(List.of(decisionWithNullDates)))
			.fk(createFkBasis(List.of(Map.of("antalForbrukade", "okänt")))));

		assertThat(facts.economicDecisionPeriods()).isEmpty();
		assertThat(facts.consumedDays()).isNull();
		assertThat(facts.allDaysConsumed()).isFalse();
	}
}
