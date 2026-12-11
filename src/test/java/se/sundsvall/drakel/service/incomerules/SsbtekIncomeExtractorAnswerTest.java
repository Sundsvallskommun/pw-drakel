package se.sundsvall.drakel.service.incomerules;

import generated.se.sundsvall.financialaid.FinancialAidResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.service.incomerules.ApplicantRole.APPLICANT;

/**
 * The answer-quality inputs read out of the SO response. The point of these is the distinction the income list cannot
 * make on its own: an organisation that could not answer and one that answered "nothing here" both contribute zero
 * incomes.
 */
class SsbtekIncomeExtractorAnswerTest {

	private static FinancialAidResponse createSoBasis(final Object... organisations) {
		return new FinancialAidResponse().so(Map.of("ArbetsloshetsersattningLista",
			Map.of("Arbetsloshetsersattning", List.of(organisations))));
	}

	@Test
	void readsOrganisationStatusAndTheStructuralSignals() {
		final var answers = SsbtekIncomeExtractor.extractAnswers(createSoBasis(Map.of(
			"SvarandeOrganisation", "Unionens a-kassa",
			"StatusSvarandeOrganisation", "1",
			"AnsoktOmErsattning", Map.of("AnsokanOmUtbetalningInlamnad", "false"),
			"Utbetalningar", List.of(Map.of("NettoEfterSkatt", "3200")))));

		assertThat(answers).singleElement().satisfies(answer -> {
			assertThat(answer.agency()).isEqualTo("so");
			assertThat(answer.organisation()).isEqualTo("Unionens a-kassa");
			assertThat(answer.status()).isEqualTo("1");
			assertThat(answer.applicationInfoPresent()).isTrue();
			assertThat(answer.paymentsPresent()).isTrue();
		});
	}

	@Test
	void keepsAnOrganisationThatSaidNothingAboutAnApplicationApartFromOneThatSaidThereIsNone() {
		final var answers = SsbtekIncomeExtractor.extractAnswers(createSoBasis(Map.of(
			"SvarandeOrganisation", "Akademikernas a-kassa",
			"StatusSvarandeOrganisation", "9")));

		assertThat(answers).singleElement().satisfies(answer -> {
			assertThat(answer.applicationInfoPresent()).isFalse();
			assertThat(answer.paymentsPresent()).isFalse();
		});
	}

	@Test
	void readsTheQualityPerOrganisationSoOneCanAnswerWhileAnotherCannot() {
		final var answers = SsbtekIncomeExtractor.extractAnswers(createSoBasis(
			Map.of("SvarandeOrganisation", "A", "StatusSvarandeOrganisation", "1",
				"Utbetalningar", List.of(Map.of("NettoEfterSkatt", "100"))),
			Map.of("SvarandeOrganisation", "B", "StatusSvarandeOrganisation", "9")));

		assertThat(answers).hasSize(2);
		assertThat(answers.getFirst().paymentsPresent()).isTrue();
		assertThat(answers.getLast().paymentsPresent()).isFalse();
	}

	@Test
	void producesAnAnswerToClassifyForAnOrganisationWithNoPayments() {
		// Reading only the income list would make an unanswerable a-kassa invisible.
		final var basis = createSoBasis(Map.of("SvarandeOrganisation", "Tom", "StatusSvarandeOrganisation", "9"));

		assertThat(SsbtekIncomeExtractor.extractIncomes(basis, APPLICANT)).isEmpty();
		assertThat(SsbtekIncomeExtractor.extractAnswers(basis)).hasSize(1);
	}

	@Test
	void carriesAMissingStatusAsNullRatherThanInventingOne() {
		final var answers = SsbtekIncomeExtractor.extractAnswers(createSoBasis(Map.of("SvarandeOrganisation", "Utan status")));

		assertThat(answers).singleElement().satisfies(answer -> assertThat(answer.status()).isNull());
	}

	@Test
	void returnsNoAnswersForANullOrEmptyBasis() {
		assertThat(SsbtekIncomeExtractor.extractAnswers(null)).isEmpty();
		assertThat(SsbtekIncomeExtractor.extractAnswers(new FinancialAidResponse())).isEmpty();
		assertThat(SsbtekIncomeExtractor.extractAnswers(new FinancialAidResponse().so(Map.of()))).isEmpty();
	}
}
