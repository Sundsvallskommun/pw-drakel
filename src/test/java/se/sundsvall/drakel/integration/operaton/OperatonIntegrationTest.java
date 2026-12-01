package se.sundsvall.drakel.integration.operaton;

import generated.se.sundsvall.operaton.CorrelationMessageDto;
import generated.se.sundsvall.operaton.EvaluateDecisionDto;
import generated.se.sundsvall.operaton.EventSubscriptionDto;
import generated.se.sundsvall.operaton.ExecutionDto;
import generated.se.sundsvall.operaton.ExternalTaskDto;
import generated.se.sundsvall.operaton.MessageCorrelationResultWithVariableDto;
import generated.se.sundsvall.operaton.ProcessInstanceDto;
import generated.se.sundsvall.operaton.ProcessInstanceWithVariablesDto;
import generated.se.sundsvall.operaton.RetriesDto;
import generated.se.sundsvall.operaton.StartProcessInstanceDto;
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
import se.sundsvall.dept44.problem.ThrowableProblem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@ExtendWith(MockitoExtension.class)
class OperatonIntegrationTest {

	private static final String DECISION_KEY = "Decision_inkomstRalista";
	private static final String ERRAND_ID = "3ddab9bd-2913-479c-bcba-2bdedc372d0b";
	private static final String PROCESS_KEY = "rakel-ekonomiskt-bistand";
	private static final String DEFINITION_ID = "rakel-ekonomiskt-bistand-nyansokan:1:3c3755ad-b1a7-11f1-af7f-7aca4f79b75a";

	@Mock
	private OperatonClient operatonClientMock;

	@Mock
	private ProcessModelCache processModelCacheMock;

	@Captor
	private ArgumentCaptor<EvaluateDecisionDto> requestCaptor;

	@Captor
	private ArgumentCaptor<StartProcessInstanceDto> startCaptor;

	@Captor
	private ArgumentCaptor<CorrelationMessageDto> correlationCaptor;

	@InjectMocks
	private OperatonIntegration operatonIntegration;

	@Test
	void evaluateDecisionSendsEveryInputTypedToTenantDrakel() {
		final var inputs = new HashMap<String, Object>();
		inputs.put("forman", "Studiehjalp");
		inputs.put("varning", true);
		inputs.put("belopp", new BigDecimal("855.50"));
		inputs.put("saknas", null);
		when(operatonClientMock.evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), any())).thenReturn(Optional.of(List.of()));

		operatonIntegration.evaluateDecision(DECISION_KEY, inputs);

		verify(operatonClientMock).evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), requestCaptor.capture());
		assertThat(requestCaptor.getValue().getVariables()).isEqualTo(Map.of(
			"forman", new VariableValueDto().type("String").value("Studiehjalp"),
			"varning", new VariableValueDto().type("Boolean").value(true),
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

	/** Only a bad request is wrong on every retry; a refused token or a rate limit may pass the next time. */
	@Test
	void evaluateDecisionLetsAnyOtherClientErrorThroughToBeRetried() {
		final var refusal = new ClientProblem(BAD_GATEWAY, "operaton error: {status=429 Too Many Requests}");
		when(operatonClientMock.evaluateDecision(eq(DECISION_KEY), eq("DRAKEL"), any())).thenThrow(refusal);

		assertThatThrownBy(() -> operatonIntegration.evaluateDecision(DECISION_KEY, Map.of("forman", "PM"))).isSameAs(refusal);
	}

	@Test
	void evaluateDecisionRefusesAnInputOfATypeItDoesNotSend() {
		assertThatThrownBy(() -> operatonIntegration.evaluateDecision(DECISION_KEY, Map.of("datum", LocalDate.of(2026, 11, 30))))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("datum");
	}

	@Test
	void findProcessInstancesLooksInTenantDrakel() {
		final var instances = List.of(new ProcessInstanceDto().id("instance-id"));
		when(operatonClientMock.findProcessInstances(ERRAND_ID, PROCESS_KEY, "DRAKEL")).thenReturn(instances);

		assertThat(operatonIntegration.findProcessInstances(ERRAND_ID, PROCESS_KEY)).isSameAs(instances);
	}

	@Test
	void startProcessStartsInTenantDrakelOnTheErrandAndReturnsTheNewInstance() {
		final var instance = new ProcessInstanceWithVariablesDto().id("instance-id");
		when(operatonClientMock.startProcessWithTenant(eq(PROCESS_KEY), eq("DRAKEL"), any())).thenReturn(instance);

		assertThat(operatonIntegration.startProcess("2281", "FINANCIAL_ASSISTANCE", ERRAND_ID, PROCESS_KEY, Map.of("applicant", "party-id"))).isSameAs(instance);

		verify(operatonClientMock).startProcessWithTenant(eq(PROCESS_KEY), eq("DRAKEL"), startCaptor.capture());
		assertThat(startCaptor.getValue().getBusinessKey()).isEqualTo(ERRAND_ID);
		assertThat(startCaptor.getValue().getVariables()).containsEntry("applicant", new VariableValueDto().type("String").value("party-id"));
	}

	@Test
	void correlateMessageReturnsTheInstanceOfTheExecutionItReached() {
		when(operatonClientMock.correlateMessage(any())).thenReturn(List.of(new MessageCorrelationResultWithVariableDto().execution(new ExecutionDto().processInstanceId("instance-id"))));

		assertThat(operatonIntegration.correlateMessage("PaymentDecisionReceived", ERRAND_ID, Map.of("paymentDecision", "APPROVED"))).contains("instance-id");

		verify(operatonClientMock).correlateMessage(correlationCaptor.capture());
		assertThat(correlationCaptor.getValue().getMessageName()).isEqualTo("PaymentDecisionReceived");
		assertThat(correlationCaptor.getValue().getBusinessKey()).isEqualTo(ERRAND_ID);
	}

	@Test
	void correlateMessageReturnsTheInstanceAMessageStartEventCreated() {
		when(operatonClientMock.correlateMessage(any())).thenReturn(List.of(new MessageCorrelationResultWithVariableDto().processInstance(new ProcessInstanceDto().id("instance-id"))));

		assertThat(operatonIntegration.correlateMessage("ErrandWithdrawn", ERRAND_ID, Map.of())).contains("instance-id");
	}

	@Test
	void correlateMessageReturnsNothingWhenTheAnswerNamesNoInstance() {
		when(operatonClientMock.correlateMessage(any())).thenReturn(List.of(new MessageCorrelationResultWithVariableDto()));

		assertThat(operatonIntegration.correlateMessage("ErrandWithdrawn", ERRAND_ID, Map.of())).isEmpty();
	}

	/**
	 * In the renewal a decision can come while the income basis is prepared; the sender must send it again, not lose it.
	 */
	@Test
	void correlateMessageAnswersAConflictWhenNoStepWaitsForTheMessage() {
		when(operatonClientMock.correlateMessage(any())).thenThrow(new ClientProblem(BAD_REQUEST, "operaton error: {message=Cannot correlate message}"));

		assertThatThrownBy(() -> operatonIntegration.correlateMessage("PaymentDecisionReceived", ERRAND_ID, Map.of()))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(CONFLICT))
			.hasMessageContaining("PaymentDecisionReceived");
	}

	@Test
	void correlateMessageLetsAnyOtherFailureThrough() {
		final var serverError = new ServerProblem(BAD_GATEWAY, "operaton error: {status=503 Service Unavailable}");
		when(operatonClientMock.correlateMessage(any())).thenThrow(serverError);

		assertThatThrownBy(() -> operatonIntegration.correlateMessage("ErrandWithdrawn", ERRAND_ID, Map.of())).isSameAs(serverError);
	}

	@Test
	void deleteProcessInstanceNeverFailsOnAMissingInstance() {
		operatonIntegration.deleteProcessInstance("instance-id");

		verify(operatonClientMock).deleteProcessInstance("instance-id", false);
	}

	@Test
	void retryStuckExternalTasksGivesEachStuckTaskOneRetryAndReturnsThem() {
		final var stuckTasks = List.of(new ExternalTaskDto().id("task-1"), new ExternalTaskDto().id("task-2"));
		when(operatonClientMock.findExternalTasks("instance-id", true)).thenReturn(stuckTasks);

		assertThat(operatonIntegration.retryStuckExternalTasks("instance-id")).isSameAs(stuckTasks);

		verify(operatonClientMock).setExternalTaskRetries("task-1", new RetriesDto().retries(1));
		verify(operatonClientMock).setExternalTaskRetries("task-2", new RetriesDto().retries(1));
	}

	/** A request this service built that the engine refuses is this service's fault, not the sender's. */
	@Test
	void findProcessInstancesTurnsA400IntoAGatewayFault() {
		when(operatonClientMock.findProcessInstances(any(), any(), any())).thenThrow(new ClientProblem(BAD_REQUEST, "operaton error"));

		assertThatThrownBy(() -> operatonIntegration.findProcessInstances(ERRAND_ID, null))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void startProcessTurnsA400IntoAGatewayFault() {
		when(operatonClientMock.startProcessWithTenant(any(), any(), any())).thenThrow(new ClientProblem(BAD_REQUEST, "operaton error"));

		assertThatThrownBy(() -> operatonIntegration.startProcess("2281", "FINANCIAL_ASSISTANCE", ERRAND_ID, PROCESS_KEY, Map.of()))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void startProcessLetsAnyOtherClientErrorThrough() {
		final var notFound = new ClientProblem(NOT_FOUND, "operaton error");
		when(operatonClientMock.startProcessWithTenant(any(), any(), any())).thenThrow(notFound);

		assertThatThrownBy(() -> operatonIntegration.startProcess("2281", "FINANCIAL_ASSISTANCE", ERRAND_ID, PROCESS_KEY, Map.of())).isSameAs(notFound);
	}

	@Test
	void deleteProcessInstanceTurnsA400IntoAGatewayFault() {
		doThrow(new ClientProblem(BAD_REQUEST, "operaton error")).when(operatonClientMock).deleteProcessInstance("instance-id", false);

		assertThatThrownBy(() -> operatonIntegration.deleteProcessInstance("instance-id"))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void retryStuckExternalTasksTurnsA400IntoAGatewayFault() {
		when(operatonClientMock.findExternalTasks("instance-id", true)).thenThrow(new ClientProblem(BAD_REQUEST, "operaton error"));

		assertThatThrownBy(() -> operatonIntegration.retryStuckExternalTasks("instance-id"))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void findProcessInstanceAnswersTheRunningInstance() {
		final var instance = new ProcessInstanceDto().id("instance-id");
		when(operatonClientMock.getProcessInstance("instance-id")).thenReturn(Optional.of(instance));

		assertThat(operatonIntegration.findProcessInstance("instance-id")).contains(instance);
	}

	/** dismiss404 on the client, so an instance that ended comes back as an empty answer rather than as a failure. */
	@Test
	void findProcessInstanceIsEmptyForAnInstanceThatEnded() {
		when(operatonClientMock.getProcessInstance("instance-id")).thenReturn(Optional.empty());

		assertThat(operatonIntegration.findProcessInstance("instance-id")).isEmpty();
	}

	@Test
	void findWaitStateNamesTheCatchEventTheInstanceWaitsAt() {
		when(operatonClientMock.getEventSubscriptions("instance-id", "message"))
			.thenReturn(List.of(subscription("handlaggare_decision", "PaymentDecisionReceived")));
		when(processModelCacheMock.getActivityName(DEFINITION_ID, "handlaggare_decision")).thenReturn("Handläggarbeslut");

		assertThat(operatonIntegration.findWaitState("instance-id", DEFINITION_ID)).contains(new WaitState("handlaggare_decision", "Handläggarbeslut"));
	}

	/**
	 * The withdrawal listens wherever the instance stands, so it must not decide where that is, whatever its id sorts as.
	 */
	@Test
	void findWaitStateLeavesTheWithdrawalOut() {
		when(operatonClientMock.getEventSubscriptions("instance-id", "message"))
			.thenReturn(List.of(subscription("aterkallad", "ErrandWithdrawn"), subscription("handlaggare_decision", "PaymentDecisionReceived")));
		when(processModelCacheMock.getActivityName(DEFINITION_ID, "handlaggare_decision")).thenReturn("Handläggarbeslut");

		assertThat(operatonIntegration.findWaitState("instance-id", DEFINITION_ID)).contains(new WaitState("handlaggare_decision", "Handläggarbeslut"));
	}

	/** While a step runs only the withdrawal listens, and an instance on a step waits for no message. */
	@Test
	void findWaitStateIsEmptyWhenOnlyTheWithdrawalListens() {
		when(operatonClientMock.getEventSubscriptions("instance-id", "message")).thenReturn(List.of(subscription("start_aterkallad", "ErrandWithdrawn")));

		assertThat(operatonIntegration.findWaitState("instance-id", DEFINITION_ID)).isEmpty();
		verifyNoInteractions(processModelCacheMock);
	}

	@Test
	void findWaitStateIsEmptyForAnInstanceWaitingForNoMessage() {
		when(operatonClientMock.getEventSubscriptions("instance-id", "message")).thenReturn(List.of());

		assertThat(operatonIntegration.findWaitState("instance-id", DEFINITION_ID)).isEmpty();
		verifyNoInteractions(processModelCacheMock);
	}

	@Test
	void findWaitStateLeavesOutASubscriptionWithoutAnActivityId() {
		when(operatonClientMock.getEventSubscriptions("instance-id", "message"))
			.thenReturn(List.of(subscription(null, "PaymentDecisionReceived")));

		assertThat(operatonIntegration.findWaitState("instance-id", DEFINITION_ID)).isEmpty();
	}

	/** The engine answers in no defined order, so an unchanged wait state would otherwise report a different event. */
	@Test
	void findWaitStateReportsTheSameEventWhateverOrderTheEngineAnswersIn() {
		final var subscriptions = List.of(subscription("await_b", "B"), subscription("await_a", "A"));
		when(operatonClientMock.getEventSubscriptions("instance-id", "message")).thenReturn(subscriptions, subscriptions.reversed());

		assertThat(operatonIntegration.findWaitState("instance-id", DEFINITION_ID)).contains(new WaitState("await_a", null));
		assertThat(operatonIntegration.findWaitState("instance-id", DEFINITION_ID)).contains(new WaitState("await_a", null));
	}

	@Test
	void getActivityNameReadsTheModel() {
		when(processModelCacheMock.getActivityName(DEFINITION_ID, "close_errand")).thenReturn("Avsluta ärende");

		assertThat(operatonIntegration.getActivityName(DEFINITION_ID, "close_errand")).isEqualTo("Avsluta ärende");
	}

	private static EventSubscriptionDto subscription(final String activityId, final String eventName) {
		return new EventSubscriptionDto().activityId(activityId).eventName(eventName).eventType("message");
	}
}
