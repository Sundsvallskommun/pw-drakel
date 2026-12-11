package se.sundsvall.drakel.service.incomerules;

import generated.se.sundsvall.financialaid.FinancialAidResponse;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.service.incomerules.ApplicantRole.APPLICANT;
import static se.sundsvall.drakel.service.incomerules.ApplicantRole.CO_APPLICANT;

class SsbtekIncomeExtractorTest {

	@Test
	void extractsSocialInsuranceAndUnemploymentBenefitPayments() {
		final var basis = new FinancialAidResponse()
			.fk(Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of(Map.of(
				"nettobelopp", Map.of("summa", "1850"),
				"datum", "2026-05-15",
				"formansfamilj", Map.of("beskrivning", "Bostadsbidrag"),
				"typ", Map.of("beskrivning", "Månad"))))))
			.so(Map.of("ArbetsloshetsersattningLista", Map.of("Arbetsloshetsersattning", List.of(
				Map.of("Utbetalningar", List.of(Map.of("NettoEfterSkatt", "3200", "Utbetalningsdatum", "2026-05-20")))))));

		final var incomes = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT);

		assertThat(incomes).hasSize(2);
		final var housingAllowance = incomes.stream().filter(i -> "Bostadsbidrag".equals(i.benefit())).findFirst().orElseThrow();
		assertThat(housingAllowance.netAmount()).isEqualByComparingTo("1850");
		// "Månad" is the payout method (the regelverk's Typ column), not its Beloppstyp - a payment without detail
		// rows has no amount type to report, and claiming one is what kept the rålista's kvittning rows unreachable
		assertThat(housingAllowance.amountType()).isNull();
		assertThat(housingAllowance.period()).isEqualTo(LocalDate.of(2026, Month.MAY, 15));
		assertThat(housingAllowance.role()).isEqualTo(APPLICANT);
		final var unemploymentBenefit = incomes.stream().filter(i -> "Arbetslöshetsersättning".equals(i.benefit())).findFirst().orElseThrow();
		assertThat(unemploymentBenefit.netAmount()).isEqualByComparingTo("3200");
		assertThat(unemploymentBenefit.period()).isEqualTo(LocalDate.of(2026, Month.MAY, 20));
	}

	@Test
	void liftsSubBenefitAmountTypeAndDaysFromTheSingleDetailRow() {
		final var basis = new FinancialAidResponse().fk(Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of(Map.of(
			"nettobelopp", Map.of("summa", "4500"),
			"datum", "2026-05-25",
			"period", Map.of("fran", "2026-04-01", "till", "2026-04-30"),
			"formansfamilj", Map.of("beskrivning", "Bostadsbidrag"),
			"typ", Map.of("beskrivning", "Månad"),
			"utbetalningsdetalj", List.of(Map.of(
				"forman", Map.of("beskrivning", "Bostadsbidrag"),
				"beloppstyp", Map.of("beskrivning", "Avdrag Soc"),
				"dagar", 30)))))));

		final var income = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT).getFirst();

		assertThat(income.subBenefit()).isEqualTo("Bostadsbidrag");
		assertThat(income.amountType()).isEqualTo("Avdrag Soc");
		assertThat(income.days()).isEqualByComparingTo("30");
		// the payment date and the period it covers are different months - both are carried
		assertThat(income.period()).isEqualTo(LocalDate.of(2026, Month.MAY, 25));
		assertThat(income.periodFrom()).isEqualTo(LocalDate.of(2026, Month.APRIL, 1));
		assertThat(income.periodTo()).isEqualTo(LocalDate.of(2026, Month.APRIL, 30));
		assertThat(income.netAmount()).isEqualByComparingTo("4500");
	}

	@Test
	void leavesDetailFieldsUnsetWhenThePaymentIsSplitOverSeveralRows() {
		final var basis = new FinancialAidResponse().fk(Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of(Map.of(
			"nettobelopp", Map.of("summa", "4500"),
			"datum", "2026-05-25",
			"period", Map.of("fran", "2026-04-01", "till", "2026-04-30"),
			"formansfamilj", Map.of("beskrivning", "Bostadsbidrag"),
			"utbetalningsdetalj", List.of(
				Map.of("forman", Map.of("beskrivning", "Bostadsbidrag"), "beloppstyp", Map.of("beskrivning", "Preliminärt bostadsbidrag"), "dagar", 30),
				Map.of("forman", Map.of("beskrivning", "Bostadsbidrag"), "beloppstyp", Map.of("beskrivning", "Avdrag Soc"), "dagar", 30)))))));

		final var income = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT).getFirst();

		// an amount split across rows has no single sub-benefit or amount type; guessing one would misclassify it
		assertThat(income.subBenefit()).isNull();
		assertThat(income.amountType()).isNull();
		assertThat(income.days()).isNull();
		// the period still comes from the payment itself, so it survives the split
		assertThat(income.periodFrom()).isEqualTo(LocalDate.of(2026, Month.APRIL, 1));
		assertThat(income.netAmount()).isEqualByComparingTo("4500");
	}

	@Test
	void fallsBackToTheLetterCodeAndToleratesAnUnreadableDayCount() {
		final var basis = new FinancialAidResponse().fk(Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of(Map.of(
			"nettobelopp", Map.of("summa", "1000"),
			"datum", "2026-05-25",
			"formansfamilj", Map.of("beskrivning", "Dagersättning"),
			"utbetalningsdetalj", List.of(Map.of(
				"forman", Map.of("id", "FP"), // no beskrivning → fall back to the code
				"beloppstyp", Map.of("id", "AFR"),
				"dagar", "inte ett tal")))))));

		final var income = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT).getFirst();

		assertThat(income.subBenefit()).isEqualTo("FP");
		assertThat(income.amountType()).isEqualTo("AFR");
		assertThat(income.days()).isNull();
		assertThat(income.periodFrom()).isNull();
	}

	@Test
	void findsBothEffectuatedAndPreliminaryFkPaymentsUnderFormansinformation() {
		final var basis = new FinancialAidResponse().fk(Map.of("formansinformation", Map.of(
			"utbetalningsuppgift", List.of(Map.of(
				"nettobelopp", Map.of("summa", "1850"),
				"datum", "2026-05-15",
				"formansfamilj", Map.of("beskrivning", "Bostadsbidrag"))),
			"preliminarautbetalningar", List.of(Map.of(
				"nettobelopp", Map.of("summa", "900"),
				"datum", "2026-05-20",
				"formansfamilj", Map.of("beskrivning", "Sjukpenning"))))));

		final var incomes = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT);

		// preliminarautbetalningar carries a payment SSBTEK has not yet effectuated - per the contract a payment
		// stops appearing there once it is, so reading both lists cannot double-count the same payment
		assertThat(incomes).hasSize(2);
		assertThat(incomes).extracting(SsbtekIncome::benefit).containsExactlyInAnyOrder("Bostadsbidrag", "Sjukpenning");
	}

	@Test
	void fallsBackOnTheIdWhenTheBenefitHasNoDescription() {
		final var basis = new FinancialAidResponse().fk(Map.of("formansinformation", Map.of("utbetalningsuppgift", Map.of(
			"nettobelopp", Map.of("summa", "500"),
			"datum", "2026-05-01",
			"formansfamilj", Map.of("id", "TFP")))));

		final var incomes = SsbtekIncomeExtractor.extractIncomes(basis, CO_APPLICANT);

		assertThat(incomes).singleElement().satisfies(income -> {
			assertThat(income.benefit()).isEqualTo("TFP");
			assertThat(income.amountType()).isNull();
			assertThat(income.role()).isEqualTo(CO_APPLICANT);
		});
	}

	@Test
	void skipsAPaymentWithoutAnAmount() {
		final var basis = new FinancialAidResponse().fk(Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of(
			Map.of("formansfamilj", Map.of("beskrivning", "Skip"))))));

		assertThat(SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT)).isEmpty();
	}

	@Test
	void toleratesBadAmountAndUnparsableDates() {
		final var basis = new FinancialAidResponse().fk(Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of(
			Map.of("nettobelopp", Map.of("summa", "abc"), "datum", "2026-05-01", "formansfamilj", Map.of("beskrivning", "X")), // bad amount → skipped
			Map.of("nettobelopp", Map.of("summa", "2000"), "datum", "2026", "formansfamilj", Map.of("beskrivning", "Dagersättning")),       // short date → null period
			Map.of("nettobelopp", Map.of("summa", "1000"), "datum", "2026-13-45", "formansfamilj", Map.of("beskrivning", "Barnbidrag")))))); // invalid date → null period

		final var incomes = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT);

		assertThat(incomes)
			.hasSize(2)
			.allSatisfy(income -> assertThat(income.period()).isNull())
			.extracting(SsbtekIncome::benefit).containsExactlyInAnyOrder("Dagersättning", "Barnbidrag");
	}

	@Test
	void carriesThePeriodAndCompensationDaysFromTheUnemploymentFund() {
		final var basis = new FinancialAidResponse().so(Map.of("ArbetsloshetsersattningLista", Map.of("Arbetsloshetsersattning", List.of(
			Map.of("Utbetalningar", List.of(Map.of(
				"NettoEfterSkatt", "3200",
				"Utbetalningsdatum", "2026-05-20",
				"AvserFrom", "2026-04-01",
				"AvserTom", "2026-04-30",
				"Ersattningsdagar", "22")))))));

		final var income = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT).getFirst();

		assertThat(income.periodFrom()).isEqualTo(LocalDate.of(2026, Month.APRIL, 1));
		assertThat(income.periodTo()).isEqualTo(LocalDate.of(2026, Month.APRIL, 30));
		// the schema types this as a decimal; it is a day count
		assertThat(income.days()).isEqualByComparingTo("22");
	}

	@Test
	void parsesThePensionAuthorityAmountAndPeriodFromTheIntegerAndFromTomShape() {
		final var basis = new FinancialAidResponse().fk(Map.of(
			"utbetalningar", List.of(Map.of(
				"utbetalningsdatum", "2026-05-15",
				"utbetalningsperiod", Map.of("from", "2026-05-01", "tom", "2026-05-31"),
				"nettobelopp", 12500, // a plain integer, not {summa: ...}
				"utbetalningsrader", List.of(Map.of(
					"utbetalningsforman", Map.of("kod", "ALP", "beskrivning", "Ålderspension"),
					"beloppstyp", Map.of("kod", "NETTO", "beskrivning", "Nettobelopp"),
					"belopp", 12500))))));

		final var income = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT).getFirst();

		assertThat(income.benefit()).isEqualTo("PM");
		assertThat(income.netAmount()).isEqualByComparingTo("12500");
		assertThat(income.period()).isEqualTo(LocalDate.of(2026, Month.MAY, 15));
		// PM's period keys are from/tom, not fran/till
		assertThat(income.periodFrom()).isEqualTo(LocalDate.of(2026, Month.MAY, 1));
		assertThat(income.periodTo()).isEqualTo(LocalDate.of(2026, Month.MAY, 31));
		assertThat(income.subBenefit()).isEqualTo("Ålderspension");
		assertThat(income.amountType()).isEqualTo("Nettobelopp");
		assertThat(income.days()).isNull();
	}

	@Test
	void leavesSubBenefitAndAmountTypeNullForAMultiRowPensionAuthorityPayment() {
		final var basis = new FinancialAidResponse().fk(Map.of(
			"utbetalningar", List.of(Map.of(
				"utbetalningsdatum", "2026-05-15",
				"nettobelopp", 8000,
				"utbetalningsrader", List.of(
					Map.of("utbetalningsforman", Map.of("kod", "ALP"), "beloppstyp", Map.of("kod", "BRUTTO"), "belopp", 9000),
					Map.of("utbetalningsforman", Map.of("kod", "ALP"), "beloppstyp", Map.of("kod", "SKATT"), "belopp", -1000))))));

		final var income = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT).getFirst();

		// two rows sum to the same net, but summing utbetalningsrader is a decision about money, not a schema reading -
		// so a split payment reports no single sub-benefit or amount type, same as the FK detail rows
		assertThat(income.subBenefit()).isNull();
		assertThat(income.amountType()).isNull();
		assertThat(income.netAmount()).isEqualByComparingTo("8000");
	}

	@Test
	void namesThePensionAuthorityBenefitPmForEffectuatedAndPmPrelForPreliminary() {
		final var basis = new FinancialAidResponse().fk(Map.of(
			"utbetalningar", List.of(Map.of("utbetalningsdatum", "2026-05-15", "nettobelopp", 1000)),
			"preliminaraUtbetalningar", List.of(Map.of("utbetalningsdatum", "2026-06-15", "nettobelopp", 1100))));

		final var incomes = SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT);

		assertThat(incomes).hasSize(2);
		assertThat(incomes).extracting(SsbtekIncome::benefit).containsExactlyInAnyOrder("PM", "PM-Prel");
	}

	@Test
	void returnsNoIncomesForANullBasis() {
		assertThat(SsbtekIncomeExtractor.extractIncomes(null, APPLICANT)).isEmpty();
	}
}
