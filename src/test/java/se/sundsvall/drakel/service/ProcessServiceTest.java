package se.sundsvall.drakel.service;

import generated.se.sundsvall.operaton.ExternalTaskDto;
import generated.se.sundsvall.operaton.ProcessInstanceDto;
import generated.se.sundsvall.operaton.ProcessInstanceWithVariablesDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.dept44.problem.ThrowableProblem;
import se.sundsvall.drakel.api.model.ErrandEvent;
import se.sundsvall.drakel.api.model.StartVariables;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;
import se.sundsvall.drakel.service.model.ReportTarget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT;

@ExtendWith(MockitoExtension.class)
class ProcessServiceTest {

	private static final String CREATE = "CREATE";
	private static final String UPDATE = "UPDATE";
	private static final String DELETE = "DELETE";
	private static final String APPROVED = "APPROVED";
	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "3ddab9bd-2913-479c-bcba-2bdedc372d0b";
	private static final String RENEWAL = "rakel-ekonomiskt-bistand-ateransokan";
	private static final String NEW_APPLICATION = "rakel-ekonomiskt-bistand-nyansokan";
	private static final String APPLICANT = "cbfdcea3-72d9-40ee-ad9c-4472b6b37bd1";
	private static final String DEFINITION_ID = "rakel-ekonomiskt-bistand-nyansokan:1:3c3755ad";

	@Mock
	private OperatonIntegration operatonIntegrationMock;

	@Mock
	private ProcessReportService processReportServiceMock;

	@Captor
	private ArgumentCaptor<Map<String, String>> startVariablesCaptor;

	@InjectMocks
	private ProcessService processService;

	private static ErrandEvent createEvent(final String eventType, final String eventSubType) {
		return ErrandEvent.create()
			.withEventId("event-id")
			.withEventType(eventType)
			.withEventSubType(eventSubType)
			.withErrandId(ERRAND_ID);
	}

	private static ErrandEvent createStartEvent(final String processKey, final StartVariables startVariables) {
		return createEvent(CREATE, "ERRAND")
			.withProcessKey(processKey)
			.withStartAllowed(true)
			.withStartVariables(startVariables);
	}

	private static StartVariables createRenewalVariables() {
		return StartVariables.create()
			.withApplicant(APPLICANT)
			.withApplicationMonth("2026-12")
			.withFromDate(LocalDate.of(2026, 10, 1))
			.withToDate(LocalDate.of(2026, 12, 31));
	}

	private void mockNoRunningProcess(final String processKey) {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, processKey)).thenReturn(List.of());
	}

	private void mockRunningProcessOfAnyKey() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, null)).thenReturn(List.of(new ProcessInstanceDto().id("instance-id").definitionKey(NEW_APPLICATION).definitionId(DEFINITION_ID)));
	}

	@Test
	void startsTheProcessWithItsStartVariablesWhenNothingRuns() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, RENEWAL)).thenReturn(List.of(), List.of(new ProcessInstanceDto().id("instance-id")));
		when(operatonIntegrationMock.startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(RENEWAL), anyMap()))
			.thenReturn(new ProcessInstanceWithVariablesDto().id("instance-id").definitionId(DEFINITION_ID));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent(RENEWAL, createRenewalVariables().withCoApplicant("co-applicant-id")));

		verify(operatonIntegrationMock).startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(RENEWAL), startVariablesCaptor.capture());
		assertThat(startVariablesCaptor.getValue()).isEqualTo(Map.of(
			"applicant", APPLICANT,
			"coApplicant", "co-applicant-id",
			"applicationMonth", "2026-12",
			"fromDate", "2026-10-01",
			"toDate", "2026-12-31"));
		verify(operatonIntegrationMock, never()).deleteProcessInstance(anyString());
		verify(processReportServiceMock).reportStarted(new ReportTarget(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "instance-id", RENEWAL, null), DEFINITION_ID);
	}

	/** Two deliveries of the start that raced each started an instance; both keep the one with the least id. */
	@Test
	void deletesItsOwnInstanceWhenARacingStartWon() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, RENEWAL))
			.thenReturn(List.of(), List.of(new ProcessInstanceDto().id("b-instance"), new ProcessInstanceDto().id("a-instance")));
		when(operatonIntegrationMock.startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(RENEWAL), anyMap()))
			.thenReturn(new ProcessInstanceWithVariablesDto().id("b-instance").definitionId(DEFINITION_ID));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent(RENEWAL, createRenewalVariables()));

		verify(operatonIntegrationMock).deleteProcessInstance("b-instance");
		verify(operatonIntegrationMock, never()).deleteProcessInstance("a-instance");
		verifyNoInteractions(processReportServiceMock);
	}

	@Test
	void deletesTheRacingInstanceWhenItsOwnWon() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, RENEWAL))
			.thenReturn(List.of(), List.of(new ProcessInstanceDto().id("b-instance"), new ProcessInstanceDto().id("a-instance")));
		when(operatonIntegrationMock.startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(RENEWAL), anyMap()))
			.thenReturn(new ProcessInstanceWithVariablesDto().id("a-instance").definitionId(DEFINITION_ID));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent(RENEWAL, createRenewalVariables()));

		verify(operatonIntegrationMock).deleteProcessInstance("b-instance");
		verify(operatonIntegrationMock, never()).deleteProcessInstance("a-instance");
		verify(processReportServiceMock).reportStarted(new ReportTarget(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "a-instance", RENEWAL, null), DEFINITION_ID);
	}

	/** The sender retries a start it saw fail, so a second start must not create a second instance. */
	@Test
	void startsNothingWhenTheErrandAlreadyHasARunningProcess() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, RENEWAL)).thenReturn(List.of(new ProcessInstanceDto().id("instance-id")));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent(RENEWAL, createRenewalVariables()));

		verify(operatonIntegrationMock, never()).startProcess(any(), any(), any(), any(), anyMap());
	}

	@Test
	void startsTheNewApplicationWithoutTheSsbtekWindow() {
		mockNoRunningProcess(NEW_APPLICATION);
		when(operatonIntegrationMock.startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(NEW_APPLICATION), anyMap()))
			.thenReturn(new ProcessInstanceWithVariablesDto().id("instance-id").definitionId(DEFINITION_ID));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent(NEW_APPLICATION, StartVariables.create().withApplicant(APPLICANT).withApplicationMonth("2026-12")));

		verify(operatonIntegrationMock).startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(NEW_APPLICATION), startVariablesCaptor.capture());
		assertThat(startVariablesCaptor.getValue()).containsOnly(
			entry("applicant", APPLICANT),
			entry("coApplicant", null),
			entry("applicationMonth", "2026-12"),
			entry("fromDate", null),
			entry("toDate", null));
	}

	@Test
	void startsNothingForAnEventThatMayNotStart() {
		mockNoRunningProcess(RENEWAL);

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent(RENEWAL, createRenewalVariables()).withStartAllowed(false));

		verify(operatonIntegrationMock, never()).startProcess(any(), any(), any(), any(), anyMap());
	}

	@Test
	void startsNothingForAnEventWithoutAProcessKey() {
		mockNoRunningProcess(null);

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent(null, createRenewalVariables()));

		verifyNoMoreInteractions(operatonIntegrationMock);
	}

	@Test
	void rejectsAProcessKeyThatMatchesNoProcess() {
		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent("alcohol-serving", createRenewalVariables())))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(UNPROCESSABLE_CONTENT));
		verifyNoInteractions(operatonIntegrationMock);
	}

	/** The key is wrong whether or not a process runs, so the event is refused before the engine is asked. */
	@Test
	void rejectsAProcessKeyThatMatchesNoProcessOnAnUpdate() {
		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, "WITHDRAWN").withProcessKey("alcohol-serving")))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(UNPROCESSABLE_CONTENT));
		verifyNoInteractions(operatonIntegrationMock);
	}

	/** The model would fail at its second step, after the errand's status was already set. */
	@Test
	void refusesToStartTheRenewalWithoutTheSsbtekWindow() {
		mockNoRunningProcess(RENEWAL);

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent(RENEWAL, createRenewalVariables().withFromDate(null).withToDate(null))))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_REQUEST))
			.hasMessageContaining("[fromDate, toDate]");
		verify(operatonIntegrationMock, never()).startProcess(any(), any(), any(), any(), anyMap());
	}

	@Test
	void refusesToStartWithoutStartVariables() {
		mockNoRunningProcess(NEW_APPLICATION);

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createStartEvent(NEW_APPLICATION, null)))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_REQUEST))
			.hasMessageContaining("[applicant, applicationMonth]");
	}

	@Test
	void correlatesTheDecisionWithItsOutcome() {
		mockRunningProcessOfAnyKey();

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, "DECISION").withDecision(APPROVED));

		verify(operatonIntegrationMock).correlateMessage("PaymentDecisionReceived", ERRAND_ID, "instance-id", Map.of("paymentDecision", "APPROVED"));
		verify(processReportServiceMock).reportCompletedOrWaitState(new ReportTarget(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "instance-id", NEW_APPLICATION, null), DEFINITION_ID);
	}

	/** Each instance is reported under the key and definition it was found with, since one the message ended is gone. */
	@Test
	void correlatesTheWithdrawalToEveryInstanceAndReportsEach() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, null)).thenReturn(List.of(
			new ProcessInstanceDto().id("instance-1").definitionKey(NEW_APPLICATION).definitionId(DEFINITION_ID),
			new ProcessInstanceDto().id("instance-2").definitionKey(RENEWAL).definitionId("renewal-definition")));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, "WITHDRAWN"));

		verify(operatonIntegrationMock).correlateMessage("ErrandWithdrawn", ERRAND_ID, "instance-1", Map.of());
		verify(operatonIntegrationMock).correlateMessage("ErrandWithdrawn", ERRAND_ID, "instance-2", Map.of());
		verify(processReportServiceMock).reportCompletedOrWaitState(new ReportTarget(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "instance-1", NEW_APPLICATION, null), DEFINITION_ID);
		verify(processReportServiceMock).reportCompletedOrWaitState(new ReportTarget(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "instance-2", RENEWAL, null), "renewal-definition");
	}

	/** The event is wrong whether or not a process runs, so the engine is not asked. */
	@Test
	void refusesADecisionEventWithoutTheDecision() {
		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, "DECISION")))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_REQUEST))
			.hasMessageContaining("A decision event must carry the decision");
		verifyNoInteractions(operatonIntegrationMock);
	}

	@Test
	void correlatesNothingForASignal() {
		mockRunningProcessOfAnyKey();

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, "SIGNAL"));

		verify(operatonIntegrationMock, never()).correlateMessage(anyString(), anyString(), anyString(), anyMap());
		verifyNoInteractions(processReportServiceMock);
	}

	/** The sender keeps the decision and delivers it again once the step that runs now waits for it. */
	@Test
	void letsAConflictThroughSoTheSenderDeliversAgain() {
		mockRunningProcessOfAnyKey();
		final var conflict = Problem.valueOf(CONFLICT, "No step waits");
		doThrow(conflict).when(operatonIntegrationMock).correlateMessage(anyString(), anyString(), anyString(), anyMap());

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, "DECISION").withDecision(APPROVED))).isSameAs(conflict);
		verifyNoInteractions(processReportServiceMock);
	}

	/** A changed errand, and an errand started again, give the step on an incident a new attempt. */
	@ParameterizedTest
	@ValueSource(strings = {
		"ERRAND", "PROCESS"
	})
	void retriesStuckTasksWithoutCorrelating(final String eventSubType) {
		mockRunningProcessOfAnyKey();
		when(operatonIntegrationMock.retryStuckExternalTasks("instance-id")).thenReturn(List.of(new ExternalTaskDto().id("task-id")));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, eventSubType));

		verify(operatonIntegrationMock).retryStuckExternalTasks("instance-id");
		verify(operatonIntegrationMock, never()).correlateMessage(anyString(), anyString(), anyString(), anyMap());
	}

	@Test
	void retriesNothingWhenAStartFindsTheProcessRunning() {
		mockRunningProcessOfAnyKey();

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(CREATE, "PROCESS"));

		verify(operatonIntegrationMock, never()).retryStuckExternalTasks(anyString());
	}

	/** A decision that meets the step on an incident gives it a new attempt, and the 409 has the sender deliver again. */
	@Test
	void retriesStuckTasksBeforeADecisionNoStepWaitsFor() {
		mockRunningProcessOfAnyKey();
		when(operatonIntegrationMock.retryStuckExternalTasks("instance-id")).thenReturn(List.of(new ExternalTaskDto().id("task-id")));
		final var conflict = Problem.valueOf(CONFLICT, "No step waits");
		doThrow(conflict).when(operatonIntegrationMock).correlateMessage("PaymentDecisionReceived", ERRAND_ID, "instance-id", Map.of("paymentDecision", "APPROVED"));

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, "DECISION").withDecision(APPROVED))).isSameAs(conflict);

		final var inOrder = inOrder(operatonIntegrationMock);
		inOrder.verify(operatonIntegrationMock).retryStuckExternalTasks("instance-id");
		inOrder.verify(operatonIntegrationMock).correlateMessage("PaymentDecisionReceived", ERRAND_ID, "instance-id", Map.of("paymentDecision", "APPROVED"));
	}

	@Test
	void costsTheRetryButNotTheEventWhenTheRetryFails() {
		mockRunningProcessOfAnyKey();
		when(operatonIntegrationMock.retryStuckExternalTasks("instance-id")).thenThrow(new IllegalStateException("engine down"));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, "ERRAND"));

		verify(operatonIntegrationMock).retryStuckExternalTasks("instance-id");
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"WITHDRAWN", "SIGNAL"
	})
	void retriesNothingForAnotherKindOfChange(final String eventSubType) {
		mockRunningProcessOfAnyKey();
		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(UPDATE, eventSubType));

		verify(operatonIntegrationMock, never()).retryStuckExternalTasks(anyString());
	}

	@Test
	void deletesTheProcessesOfADeletedErrand() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, null)).thenReturn(List.of(new ProcessInstanceDto().id("instance-1"), new ProcessInstanceDto().id("instance-2")));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, createEvent(DELETE, null).withProcessKey(RENEWAL));

		verify(operatonIntegrationMock).deleteProcessInstance("instance-1");
		verify(operatonIntegrationMock).deleteProcessInstance("instance-2");
		verifyNoInteractions(processReportServiceMock);
	}
}
