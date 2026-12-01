package se.sundsvall.drakel.service.incomerules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.service.incomerules.ApplicantRole.APPLICANT;

/**
 * How FK's day counts are read. The values are assumed, not verified against FK; the shape follows LEFI. A test fails
 * when the behaviour changes, so correcting an assumption later is a matter of changing the case.
 */
class SsbtekFkDayCountAssumptionTest {

	private static Map<String, Object> createPayment(final String benefit, final String datum, final String fran,
		final String till, final String net, final List<Object> details) {
		return Map.of(
			"formansfamilj", Map.of("id", "X", "beskrivning", benefit),
			"datum", datum,
			"period", Map.of("fran", fran, "till", till),
			"nettobelopp", Map.of("summa", net, "valuta", "SEK"),
			"utbetalningsdetalj", details);
	}

	private static Map<String, Object> createDetail(final String amountType, final Object days) {
		return Map.of(
			"forman", Map.of("beskrivning", "Föräldrapenning"),
			"beloppstyp", Map.of("beskrivning", amountType),
			"dagar", days);
	}

	@SafeVarargs
	private static List<SsbtekIncome> extract(final Map<String, Object>... payments) {
		return SsbtekIncomeExtractor.extractIncomes(
			Map.of("fk", Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of((Object[]) payments)))), APPLICANT);
	}

	@Test
	void aHalfDayIsCarriedAsAHalfDay() {
		final var income = extract(createPayment("Föräldrapenning", "2026-09-18", "2026-09-15", "2026-09-15", "420",
			List.of(createDetail("Belopp", 0.5)))).getFirst();

		assertThat(income.days()).isEqualByComparingTo("0.5");
		assertThat(income.days()).isNotEqualByComparingTo(BigDecimal.ZERO);
	}

	/**
	 * Two periods with a gap between them (11-19 September) are both read, and the gap is not flagged: the period checks
	 * in {@code rakel-eb-periodkontroll} are not called from here.
	 */
	@Test
	void aGapBetweenTwoPeriodsIsCarriedButNotFlagged() {
		final var incomes = extract(
			createPayment("Föräldrapenning", "2026-09-14", "2026-09-01", "2026-09-10", "4200", List.of(createDetail("Belopp", 10))),
			createPayment("Föräldrapenning", "2026-09-30", "2026-09-20", "2026-09-30", "4620", List.of(createDetail("Belopp", 11))));

		assertThat(incomes).hasSize(2);
		assertThat(incomes.getFirst().periodTo()).isEqualTo(LocalDate.of(2026, Month.SEPTEMBER, 10));
		assertThat(incomes.getLast().periodFrom()).isEqualTo(LocalDate.of(2026, Month.SEPTEMBER, 20));
		assertThat(incomes).allSatisfy(income -> assertThat(income.days()).isNotNull());
	}
}
