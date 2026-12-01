package se.sundsvall.drakel.service.incomerules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class StudiehjalpSeptemberRuleTest {

	private static final YearMonth OCTOBER = YearMonth.of(2026, Month.OCTOBER);

	private static SsbtekIncome createStudiehjalp(final String paidOn) {
		return new SsbtekIncome("Studiehjalp", null, "Månad", new BigDecimal("1250"), LocalDate.parse(paidOn), ApplicantRole.APPLICANT);
	}

	private static SsbtekIncome createOtherIncome(final String benefit, final String paidOn) {
		return new SsbtekIncome(benefit, null, "Månad", new BigDecimal("900"), LocalDate.parse(paidOn), ApplicantRole.APPLICANT);
	}

	@Test
	void warnsWhenJunePaidAndSeptemberDidNot() {
		final var warning = StudiehjalpSeptemberRule.findWarning(OCTOBER, List.of(createStudiehjalp("2026-06-30")));

		assertThat(warning).contains("Studiehjälp utbetalades i juni men utbetalning saknas i september – kontrollera om ungdom ska ha studiehjälp");
	}

	@Test
	void staysSilentWhenSeptemberPaidToo() {
		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, List.of(createStudiehjalp("2026-06-30"), createStudiehjalp("2026-09-29")))).isEmpty();
	}

	@Test
	void staysSilentWhenJuneNeverPaid() {
		// No studiehjälp before the summer — there is nothing that can have stopped.
		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, List.of(createStudiehjalp("2026-09-29")))).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"2026-09", "2026-11", "2026-01", "2027-06"
	})
	void appliesOnlyToAnOctoberApplication(final String applicationMonth) {
		assertThat(StudiehjalpSeptemberRule.appliesTo(YearMonth.parse(applicationMonth))).isFalse();
		assertThat(StudiehjalpSeptemberRule.findWarning(YearMonth.parse(applicationMonth), List.of(createStudiehjalp("2026-06-30")))).isEmpty();
	}

	@Test
	void appliesToOctober() {
		assertThat(StudiehjalpSeptemberRule.appliesTo(OCTOBER)).isTrue();
	}

	@Test
	void ignoresOtherBenefitsEntirely() {
		// Studiemedel is a different benefit with its own rhythm; it must not stand in for studiehjälp in either month.
		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, List.of(createOtherIncome("Studiemedel", "2026-06-30")))).isEmpty();
		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, List.of(createStudiehjalp("2026-06-30"), createOtherIncome("Studiemedel", "2026-09-29")))).isPresent();
	}

	@Test
	void looksAtTheApplicationYearOnly() {
		// A payment in June of some earlier year says nothing about this autumn.
		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, List.of(createStudiehjalp("2025-06-30")))).isEmpty();
	}

	@Test
	void matchesTheBenefitNameCaseInsensitively() {
		final var oddCase = new SsbtekIncome("STUDIEHJALP", null, null, BigDecimal.ONE, LocalDate.parse("2026-06-30"), ApplicantRole.APPLICANT);

		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, List.of(oddCase))).isPresent();
	}

	@Test
	void survivesNullsAndAnEmptyAnswer() {
		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, null)).isEmpty();
		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, List.of())).isEmpty();
		assertThat(StudiehjalpSeptemberRule.findWarning(null, List.of(createStudiehjalp("2026-06-30")))).isEmpty();
		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, Arrays.asList((SsbtekIncome) null))).isEmpty();
	}

	@Test
	void ignoresAPaymentWithNoDateAtAll() {
		final var undated = new SsbtekIncome("Studiehjalp", null, null, BigDecimal.ONE, null, ApplicantRole.APPLICANT);

		assertThat(StudiehjalpSeptemberRule.findWarning(OCTOBER, List.of(undated))).isEmpty();
	}

	@Test
	void readsFromJuneOfTheApplicationYear() {
		assertThat(StudiehjalpSeptemberRule.toFirstMonthToRead(OCTOBER)).isEqualTo(YearMonth.of(2026, Month.JUNE));
	}
}
