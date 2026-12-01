package se.sundsvall.drakel.service;

import generated.se.sundsvall.operaton.ExternalTaskDto;
import generated.se.sundsvall.operaton.ProcessInstanceDto;
import generated.se.sundsvall.operaton.ProcessInstanceWithVariablesDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT;
import static se.sundsvall.drakel.api.model.ErrandEvent.Decision.APPROVED;
import static se.sundsvall.drakel.api.model.ErrandEvent.EventType.CREATE;
import static se.sundsvall.drakel.api.model.ErrandEvent.EventType.DELETE;
import static se.sundsvall.drakel.api.model.ErrandEvent.EventType.UPDATE;

@ExtendWith(MockitoExtension.class)
class ProcessServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "3ddab9bd-2913-479c-bcba-2bdedc372d0b";
	private static final String RENEWAL = "rakel-ekonomiskt-bistand";
	private static final String NEW_APPLICATION = "rakel-ekonomiskt-bistand-nyansokan";
	private static final String APPLICANT = "cbfdcea3-72d9-40ee-ad9c-4472b6b37bd1";

	@Mock
	private OperatonIntegration operatonIntegrationMock;

	@Captor
	private ArgumentCaptor<Map<String, String>> startVariablesCaptor;

	@InjectMocks
	private ProcessService processService;

	private static ErrandEvent event(final ErrandEvent.EventType eventType, final String eventSubType) {
		return ErrandEvent.create()
			.withEventId("event-id")
			.withEventType(eventType)
			.withEventSubType(eventSubType)
			.withErrandId(ERRAND_ID);
	}

	private static ErrandEvent startEvent(final String processKey, final StartVariables startVariables) {
		return event(CREATE, "ERRAND")
			.withProcessKey(processKey)
			.withStartAllowed(true)
			.withStartVariables(startVariables);
	}

	private static StartVariables renewalVariables() {
		return StartVariables.create()
			.withApplicant(APPLICANT)
			.withApplicationMonth("2026-12")
			.withFromDate(LocalDate.of(2026, 10, 1))
			.withToDate(LocalDate.of(2026, 12, 31));
	}

	private void noRunningProcess(final String processKey) {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, processKey)).thenReturn(List.of());
	}

	private void runningProcess() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, null)).thenReturn(List.of(new ProcessInstanceDto().id("instance-id")));
	}

	@Test
	void startsTheProcessWithItsStartVariablesWhenNothingRuns() {
		noRunningProcess(RENEWAL);
		when(operatonIntegrationMock.startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(RENEWAL), anyMap()))
			.thenReturn(new ProcessInstanceWithVariablesDto().id("instance-id"));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, startEvent(RENEWAL, renewalVariables().withCoApplicant("co-applicant-id")));

		verify(operatonIntegrationMock).startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(RENEWAL), startVariablesCaptor.capture());
		assertThat(startVariablesCaptor.getValue()).isEqualTo(Map.of(
			"applicant", APPLICANT,
			"coApplicant", "co-applicant-id",
			"applicationMonth", "2026-12",
			"fromDate", "2026-10-01",
			"toDate", "2026-12-31"));
	}

	/** The sender retries a start it saw fail, so a second start must not create a second instance. */
	@Test
	void startsNothingWhenTheErrandAlreadyHasARunningProcess() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, RENEWAL)).thenReturn(List.of(new ProcessInstanceDto().id("instance-id")));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, startEvent(RENEWAL, renewalVariables()));

		verify(operatonIntegrationMock, never()).startProcess(any(), any(), any(), any(), anyMap());
	}

	@Test
	void startsTheNewApplicationWithoutTheSsbtekWindow() {
		noRunningProcess(NEW_APPLICATION);
		when(operatonIntegrationMock.startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(NEW_APPLICATION), anyMap()))
			.thenReturn(new ProcessInstanceWithVariablesDto().id("instance-id"));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, startEvent(NEW_APPLICATION, StartVariables.create().withApplicant(APPLICANT).withApplicationMonth("2026-12")));

		verify(operatonIntegrationMock).startProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(NEW_APPLICATION), anyMap());
	}

	@Test
	void startsNothingForAnEventThatMayNotStart() {
		noRunningProcess(RENEWAL);

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, startEvent(RENEWAL, renewalVariables()).withStartAllowed(false));

		verify(operatonIntegrationMock, never()).startProcess(any(), any(), any(), any(), anyMap());
	}

	@Test
	void startsNothingForAnEventWithoutAProcessKey() {
		noRunningProcess(null);

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, "DECISION").withDecision(APPROVED));

		verifyNoMoreInteractions(operatonIntegrationMock);
	}

	@Test
	void rejectsAProcessKeyThatIsNotDeployed() {
		noRunningProcess("alcohol-serving");

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, startEvent("alcohol-serving", renewalVariables())))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(UNPROCESSABLE_CONTENT));
	}

	/** The model would fail at its second step, after the errand's status was already set. */
	@Test
	void refusesToStartTheRenewalWithoutTheSsbtekWindow() {
		noRunningProcess(RENEWAL);

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, startEvent(RENEWAL, renewalVariables().withFromDate(null).withToDate(null))))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_REQUEST))
			.hasMessageContaining("[fromDate, toDate]");
		verify(operatonIntegrationMock, never()).startProcess(any(), any(), any(), any(), anyMap());
	}

	@Test
	void refusesToStartWithoutStartVariables() {
		noRunningProcess(NEW_APPLICATION);

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, startEvent(NEW_APPLICATION, null)))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_REQUEST))
			.hasMessageContaining("[applicant, applicationMonth]");
	}

	@Test
	void correlatesTheDecisionWithItsOutcome() {
		runningProcess();
		when(operatonIntegrationMock.correlateMessage("PaymentDecisionReceived", ERRAND_ID, Map.of("paymentDecision", "APPROVED"))).thenReturn(Optional.of("instance-id"));
		when(operatonIntegrationMock.retryStuckExternalTasks("instance-id")).thenReturn(List.of());

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, "DECISION").withDecision(APPROVED));

		verify(operatonIntegrationMock).correlateMessage("PaymentDecisionReceived", ERRAND_ID, Map.of("paymentDecision", "APPROVED"));
	}

	@Test
	void refusesADecisionEventWithoutTheDecision() {
		runningProcess();

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, "DECISION")))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_REQUEST));
		verify(operatonIntegrationMock, never()).correlateMessage(anyString(), anyString(), anyMap());
	}

	@Test
	void correlatesTheWithdrawal() {
		runningProcess();
		when(operatonIntegrationMock.correlateMessage("ErrandWithdrawn", ERRAND_ID, Map.of())).thenReturn(Optional.of("instance-id"));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, "WITHDRAWN"));

		verify(operatonIntegrationMock).correlateMessage("ErrandWithdrawn", ERRAND_ID, Map.of());
	}

	@Test
	void correlatesASignalByItsName() {
		runningProcess();
		when(operatonIntegrationMock.correlateMessage("SomeMessage", ERRAND_ID, Map.of())).thenReturn(Optional.empty());

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, "SIGNAL").withSignalName("SomeMessage"));

		verify(operatonIntegrationMock).correlateMessage("SomeMessage", ERRAND_ID, Map.of());
	}

	@Test
	void refusesASignalEventWithoutTheSignalName() {
		runningProcess();

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, "SIGNAL")))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_REQUEST))
			.hasMessageContaining("A signal event must carry the signal name");
		verify(operatonIntegrationMock, never()).correlateMessage(anyString(), anyString(), anyMap());
	}

	/** The sender keeps the decision and delivers it again once the step that runs now waits for it. */
	@Test
	void letsAConflictThroughSoTheSenderDeliversAgain() {
		runningProcess();
		final var conflict = Problem.valueOf(CONFLICT, "No step waits");
		when(operatonIntegrationMock.correlateMessage(anyString(), anyString(), anyMap())).thenThrow(conflict);

		assertThatThrownBy(() -> processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, "DECISION").withDecision(APPROVED))).isSameAs(conflict);
	}

	@Test
	void retriesStuckTasksAfterAnErrandChangeWithoutCorrelating() {
		runningProcess();
		when(operatonIntegrationMock.retryStuckExternalTasks("instance-id")).thenReturn(List.of(new ExternalTaskDto().id("task-id")));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, "ERRAND"));

		verify(operatonIntegrationMock).retryStuckExternalTasks("instance-id");
		verify(operatonIntegrationMock, never()).correlateMessage(anyString(), anyString(), anyMap());
	}

	@Test
	void aFailedRetryCostsTheRetryButNotTheEvent() {
		runningProcess();
		when(operatonIntegrationMock.retryStuckExternalTasks("instance-id")).thenThrow(new IllegalStateException("engine down"));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, "ERRAND"));

		verify(operatonIntegrationMock).retryStuckExternalTasks("instance-id");
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"WITHDRAWN", "SIGNAL"
	})
	void retriesNothingForAnotherKindOfChange(final String eventSubType) {
		runningProcess();
		when(operatonIntegrationMock.correlateMessage(anyString(), anyString(), anyMap())).thenReturn(Optional.empty());

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(UPDATE, eventSubType).withSignalName("SomeMessage"));

		verify(operatonIntegrationMock, never()).retryStuckExternalTasks(anyString());
	}

	@Test
	void deletesTheProcessesOfADeletedErrand() {
		when(operatonIntegrationMock.findProcessInstances(ERRAND_ID, null)).thenReturn(List.of(new ProcessInstanceDto().id("instance-1"), new ProcessInstanceDto().id("instance-2")));

		processService.handleErrandEvent(MUNICIPALITY_ID, NAMESPACE, event(DELETE, null).withProcessKey(RENEWAL));

		verify(operatonIntegrationMock).deleteProcessInstance("instance-1");
		verify(operatonIntegrationMock).deleteProcessInstance("instance-2");
	}
}
