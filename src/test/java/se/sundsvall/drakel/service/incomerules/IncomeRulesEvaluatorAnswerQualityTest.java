package se.sundsvall.drakel.service.incomerules;

import java.time.Month;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.service.incomerules.IncomeRulesEvaluator.ANSWER_QUALITY_DECISION_KEY;

/**
 * Classification of how far a responding organisation's answer can be trusted.
 * <p>
 * Every test here is ultimately the same assertion: nothing may quietly become {@code SVARAT}. An unknown code, a
 * missing table and an engine failure must all end up as "kunde inte kontrolleras", because the alternative is a
 * normberäkning that silently claims the sökande has no a-kassa income.
 */
@ExtendWith(MockitoExtension.class)
class IncomeRulesEvaluatorAnswerQualityTest {

	private static final YearMonth MONTH = YearMonth.of(2026, Month.OCTOBER);

	@Mock
	private OperatonIntegration operatonIntegrationMock;

	@InjectMocks
	private IncomeRulesEvaluator evaluator;

	private static AgencyAnswer createAnswer() {
		return new AgencyAnswer("so", "Unionens a-kassa", "1", false, false);
	}

	private void stubAnswerQuality(final Map<String, Object> row) {
		when(operatonIntegrationMock.evaluateDecision(eq(ANSWER_QUALITY_DECISION_KEY), anyMap())).thenReturn(List.of(row));
	}

	@Test
	void carriesTheVerdictAndRuleTextFromTheTable() {
		stubAnswerQuality(Map.of("kvalitet", "SVARAT", "regel", "Organisationen har lämnat utbetalningar"));

		final var result = evaluator.evaluate(List.of(), List.of(createAnswer()), MONTH);

		assertThat(result.answers()).singleElement().satisfies(classified -> {
			assertThat(classified.quality()).isEqualTo("SVARAT");
			assertThat(classified.rule()).isEqualTo("Organisationen har lämnat utbetalningar");
			assertThat(classified.isUnverifiable()).isFalse();
			assertThat(classified.answer().organisation()).isEqualTo("Unionens a-kassa");
		});
	}

	@Test
	void anUnverifiableVerdictIsFlagged() {
		stubAnswerQuality(Map.of("kvalitet", "EJ_KONTROLLERBAR", "regel", "Statuskodens innebörd är inte fastställd"));

		assertThat(evaluator.evaluate(List.of(), List.of(createAnswer()), MONTH).answers())
			.singleElement()
			.satisfies(classified -> assertThat(classified.isUnverifiable()).isTrue());
	}

	@Test
	void aTableThatReturnsNoQualityDegradesToUnverifiable() {
		stubAnswerQuality(Map.of("regel", "rad utan kvalitet"));

		assertThat(evaluator.evaluate(List.of(), List.of(createAnswer()), MONTH).answers())
			.singleElement()
			.satisfies(classified -> assertThat(classified.quality()).isEqualTo("EJ_KONTROLLERBAR"));
	}

	@Test
	void aBlankQualityDegradesToUnverifiable() {
		stubAnswerQuality(Map.of("kvalitet", "   "));

		assertThat(evaluator.evaluate(List.of(), List.of(createAnswer()), MONTH).answers())
			.singleElement()
			.satisfies(classified -> assertThat(classified.quality()).isEqualTo("EJ_KONTROLLERBAR"));
	}

	@Test
	void anUndeployedTableDegradesInsteadOfFailingTheWholeEvaluation() {
		// Deploy ordering must not be able to take the income rules down, and a missing regelverk is not a clean bill
		// of health.
		when(operatonIntegrationMock.evaluateDecision(eq(ANSWER_QUALITY_DECISION_KEY), anyMap()))
			.thenThrow(new IllegalStateException("no decision definition deployed with key"));

		final var result = evaluator.evaluate(List.of(), List.of(createAnswer()), MONTH);

		assertThat(result.answers()).singleElement().satisfies(classified -> {
			assertThat(classified.quality()).isEqualTo("EJ_KONTROLLERBAR");
			assertThat(classified.rule()).isEqualTo("Regelverket för svarskvalitet kunde inte utvärderas");
		});
	}

	@Test
	void noAnswersMeansNothingWasCheckedNotThatEverythingAnswered() {
		assertThat(evaluator.evaluate(List.of(), List.of(), MONTH).answers()).isEmpty();
		assertThat(evaluator.evaluate(List.of(), null, MONTH).answers()).isEmpty();
	}

	@Test
	void theIncomeOnlyOverloadClassifiesNoAnswers() {
		assertThat(evaluator.evaluate(List.of(), MONTH).answers()).isEmpty();
	}
}
