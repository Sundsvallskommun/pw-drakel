package se.sundsvall.drakel.service.incomerules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SsbtekIncomeTest {

	@Test
	void toChildKeepsTheIncomeAndTagsItWithTheChild() {
		final var income = new SsbtekIncome("Barnpension", "Skattepliktig barnpension", "Månad", new BigDecimal("1200"), LocalDate.of(2026, Month.JUNE, 25),
			LocalDate.of(2026, Month.JUNE, 1), LocalDate.of(2026, Month.JUNE, 30), BigDecimal.TEN, ApplicantRole.APPLICANT);

		final var child = income.toChild("child-1");

		assertThat(income.partyId()).isNull();
		assertThat(child.role()).isEqualTo(ApplicantRole.CHILD);
		assertThat(child.partyId()).isEqualTo("child-1");
		assertThat(child).usingRecursiveComparison().ignoringFields("role", "partyId").isEqualTo(income);
	}

	@Test
	void attributionDateIsThePaymentDateEvenWhenItCoversAnotherMonth() {
		final var income = new SsbtekIncome("Bostadsbidrag", null, null, new BigDecimal("4500"), LocalDate.of(2026, Month.OCTOBER, 2),
			LocalDate.of(2026, Month.SEPTEMBER, 1), LocalDate.of(2026, Month.SEPTEMBER, 30), null, ApplicantRole.APPLICANT);

		assertThat(income.getAttributionDate()).isEqualTo(LocalDate.of(2026, Month.OCTOBER, 2));
	}

	@Test
	void attributionDateFallsBackOnThePeriodStart() {
		final var income = new SsbtekIncome("Studiemedel", null, null, new BigDecimal("3000"), null,
			LocalDate.of(2027, Month.JANUARY, 4), LocalDate.of(2027, Month.JANUARY, 31), null, ApplicantRole.APPLICANT);

		assertThat(income.getAttributionDate()).isEqualTo(LocalDate.of(2027, Month.JANUARY, 4));
	}
}
