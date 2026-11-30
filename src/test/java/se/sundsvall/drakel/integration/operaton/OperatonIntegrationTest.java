package se.sundsvall.drakel.integration.operaton;

import generated.se.sundsvall.operaton.EvaluateDecisionDto;
import generated.se.sundsvall.operaton.VariableValueDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.exception.ServerProblem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@ExtendWith(MockitoExtension.class)
class OperatonIntegrationTest {

	private static final String DECISION_KEY = "Decision_inkomstRalista";

	@Mock
	private OperatonClient operatonClientMock;

	@Captor
	private ArgumentCaptor<EvaluateDecisionDto> requestCaptor;

	@InjectMocks
	private OperatonIntegration operatonIntegration;

	@Test
	void evaluateDecisionSendsEveryInputTypedToTenantDrakel() {
		final var inputs = new HashMap<String, Object>();
		inputs.put("forman", "Studiehjalp");
		inputs.put("varning", true);
		inputs.put("dagar", 22);
		inputs.put("id", 4711L);
		inputs.put("belopp", new BigDecimal("855.50"));
		inputs.put("saknas", null);
		when(operatonClientMock.evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), any())).thenReturn(Optional.of(List.of()));

		operatonIntegration.evaluateDecision(DECISION_KEY, inputs);

		verify(operatonClientMock).evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), requestCaptor.capture());
		assertThat(requestCaptor.getValue().getVariables()).isEqualTo(Map.of(
			"forman", new VariableValueDto().type("String").value("Studiehjalp"),
			"varning", new VariableValueDto().type("Boolean").value(true),
			"dagar", new VariableValueDto().type("Integer").value(22),
			"id", new VariableValueDto().type("Long").value(4711L),
			"belopp", new VariableValueDto().type("Double").value(855.5),
			"saknas", new VariableValueDto().type("Null")));
	}

	@Test
	void evaluateDecisionAnswersTheValuesOfEveryMatchedRule() {
		when(operatonClientMock.evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), any())).thenReturn(Optional.of(List.of(
			Map.of("atgard", new VariableValueDto().type("String").value("TA_MED"), "varning", new VariableValueDto().type("Boolean").value(false)),
			Map.of("atgard", new VariableValueDto().type("String").value("EJ_TA_MED")))));

		assertThat(operatonIntegration.evaluateDecision(DECISION_KEY, Map.of("forman", "PM")))
			.containsExactly(Map.of("atgard", "TA_MED", "varning", false), Map.of("atgard", "EJ_TA_MED"));
	}

	@Test
	void evaluateDecisionAnswersNoRowsWhenNoRuleMatched() {
		when(operatonClientMock.evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), any())).thenReturn(Optional.of(List.of()));

		assertThat(operatonIntegration.evaluateDecision(DECISION_KEY, Map.of("forman", "PM"))).isEmpty();
	}

	/** Without the decision in the tenant no run can succeed, and an empty answer would read as no rule matching. */
	@Test
	void evaluateDecisionRaisesAnIncidentForADecisionTheTenantDoesNotHave() {
		when(operatonClientMock.evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> operatonIntegration.evaluateDecision(DECISION_KEY, Map.of("forman", "PM")))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Decision 'Decision_inkomstRalista' is not published in tenant DRAKEL");
	}

	@Test
	void evaluateDecisionRaisesAnIncidentForInputsTheEngineRefuses() {
		when(operatonClientMock.evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), any()))
			.thenThrow(new ClientProblem(BAD_REQUEST, "operaton error: {detail=Cannot evaluate, status=400 Bad Request, title=InvalidRequestException}"));

		assertThatThrownBy(() -> operatonIntegration.evaluateDecision(DECISION_KEY, Map.of("forman", "PM")))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Operaton refused to evaluate decision 'Decision_inkomstRalista'");
	}

	@Test
	void evaluateDecisionLetsAServerErrorThroughToBeRetried() {
		final var serverError = new ServerProblem(BAD_GATEWAY, "operaton error: {status=503 Service Unavailable}");
		when(operatonClientMock.evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), any())).thenThrow(serverError);

		assertThatThrownBy(() -> operatonIntegration.evaluateDecision(DECISION_KEY, Map.of("forman", "PM"))).isSameAs(serverError);
	}

	@Test
	void evaluateDecisionRefusesAnInputOfATypeItDoesNotSend() {
		assertThatThrownBy(() -> operatonIntegration.evaluateDecision(DECISION_KEY, Map.of("datum", LocalDate.of(2026, 11, 30))))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("datum");
	}
}
