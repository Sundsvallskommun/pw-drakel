package se.sundsvall.drakel.businesslogic.worker;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import generated.se.sundsvall.caremanagement.ProcessActivity;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.camunda.bpm.client.exception.BadRequestException;
import org.camunda.bpm.client.exception.EngineException;
import org.camunda.bpm.client.exception.NotFoundException;
import org.camunda.bpm.client.exception.RestException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.drakel.Constants;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.service.ProcessReportService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AbstractTaskWorkerTest {

	private static class Worker extends AbstractTaskWorker {

		Worker(ProcessReportService processReportService, FailureHandler failureHandler) {
			super(processReportService, failureHandler);
		}

		@Override
		public Map<String, Object> executeBusinessLogic(ExternalTask externalTask) {
			return Map.of("key", "value");
		}
	}

	@Mock
	private ExternalTask externalTaskMock;

	@Mock
	private ExternalTaskService externalTaskServiceMock;

	@Mock
	private FailureHandler failureHandlerMock;

	@Mock
	private ProcessReportService processReportServiceMock;

	@InjectMocks
	private Worker worker;

	@BeforeEach
	void clearRequestId() {
		// Guard against request id state leaking in from another test on this thread
		for (var i = 0; (i < 10) && (RequestId.get() != null); i++) {
			RequestId.reset();
		}
	}

	/** A task that is gone was taken away by a cancellation; that is no failure, but the instance's state is reported. */
	@Test
	void leavesATaskThatIsGoneWithoutAFailure() {
		doThrow(new NotFoundException("gone", null)).when(externalTaskServiceMock).complete(any(), any());

		assertThatNoException().isThrownBy(() -> worker.execute(externalTaskMock, externalTaskServiceMock));

		verifyNoInteractions(failureHandlerMock);
		verify(processReportServiceMock, never()).reportStepCompleted(any(), any());
		verify(processReportServiceMock).reportTaskGone(externalTaskMock);
	}

	/** The engine refused the completion itself, so waiting for the lock would only have it refused again. */
	@Test
	void raisesAnIncidentWhenTheEngineRefusesTheCompletion() {
		doThrow(new BadRequestException("Bad request", new RestException("message", "type", 400))).when(externalTaskServiceMock).complete(any(), any());

		worker.execute(externalTaskMock, externalTaskServiceMock);

		verify(failureHandlerMock).raiseIncident(externalTaskServiceMock, externalTaskMock, "BadRequestException caused by RestException");
		verify(processReportServiceMock, never()).reportStepCompleted(any(), any());
	}

	@Test
	void raisesAnIncidentWhenTheEngineFailsTheCompletion() {
		doThrow(new EngineException("Internal error", new RestException("message", "type", 0))).when(externalTaskServiceMock).complete(any(), any());

		worker.execute(externalTaskMock, externalTaskServiceMock);

		verify(failureHandlerMock).raiseIncident(externalTaskServiceMock, externalTaskMock, "EngineException caused by RestException");
		verify(failureHandlerMock, never()).reportRetryableFailure(any(), any(), any());
	}

	/** RUNNING before the step runs, and the state the process stands at once the task is completed. */
	@Test
	void executeReportsRunningBeforeTheStepAndTheStateAfterTheCompletion() {
		final var inOrder = inOrder(processReportServiceMock, externalTaskServiceMock);

		worker.execute(externalTaskMock, externalTaskServiceMock);

		inOrder.verify(processReportServiceMock).reportRunning(externalTaskMock);
		inOrder.verify(externalTaskServiceMock).complete(externalTaskMock, Map.of("key", "value"));
		inOrder.verify(processReportServiceMock).reportStepCompleted(externalTaskMock, List.of());
		verifyNoMoreInteractions(processReportServiceMock);
	}

	@Test
	void executeReportsTheActivitiesAStepReturned() {
		final var activity = new ProcessActivity("ARCHIVE", OffsetDateTime.parse("2026-11-10T10:00:00Z"));
		final var stepWorker = new AbstractTaskWorker(processReportServiceMock, failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask) {
				return Map.of();
			}

			@Override
			protected StepResult executeStep(ExternalTask externalTask) {
				return new StepResult(Map.of("key", "value"), List.of(activity));
			}
		};

		stepWorker.execute(externalTaskMock, externalTaskServiceMock);

		verify(externalTaskServiceMock).complete(externalTaskMock, Map.of("key", "value"));
		verify(processReportServiceMock).reportStepCompleted(externalTaskMock, List.of(activity));
	}

	@Test
	void executeStepAnswersTheVariablesOfTheStepWithoutActivities() {
		assertThat(worker.executeStep(externalTaskMock)).isEqualTo(new StepResult(Map.of("key", "value"), List.of()));
	}

	/** A step that failed leaves the report to the failure handler. */
	@Test
	void executeReportsNoStateAfterAFailingStep() {
		final var throwingWorker = new AbstractTaskWorker(processReportServiceMock, failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask) {
				throw new IllegalStateException("Boom");
			}
		};

		throwingWorker.execute(externalTaskMock, externalTaskServiceMock);

		verify(processReportServiceMock).reportRunning(externalTaskMock);
		verifyNoMoreInteractions(processReportServiceMock);
	}

	/** A completion that may not have reached the engine is left to the lock, so the step is not run again at once. */
	@Test
	void executeLogsAFailedCompletionWithoutReportingAFailure() {
		final var logAppender = new ListAppender<ILoggingEvent>();
		logAppender.start();
		((Logger) LoggerFactory.getLogger(Worker.class)).addAppender(logAppender);
		doThrow(new IllegalStateException("Engine down")).when(externalTaskServiceMock).complete(any(), any());

		try {
			worker.execute(externalTaskMock, externalTaskServiceMock);
		} finally {
			((Logger) LoggerFactory.getLogger(Worker.class)).detachAppender(logAppender);
		}

		verifyNoInteractions(failureHandlerMock);
		verify(processReportServiceMock, never()).reportStepCompleted(any(), any());
		assertThat(logAppender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.ERROR);
		assertThat(RequestId.get()).isNull();
	}

	/**
	 * RequestId.init() only writes to the MDC when the thread local counter is zero. Without a matching reset() every task
	 * after the first one on a worker thread would keep logging under the request id of that first task.
	 */
	@Test
	void executeSetsRequestIdPerTaskAndClearsItAfterwards() {
		// Arrange
		final var firstRequestId = UUID.randomUUID().toString();
		final var secondRequestId = UUID.randomUUID().toString();
		final var observedRequestIds = new ArrayList<String>();

		final var recordingWorker = new AbstractTaskWorker(processReportServiceMock, failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask) {
				observedRequestIds.add(RequestId.get());
				return Map.of();
			}
		};

		when(externalTaskMock.getVariable(Constants.PROCESS_VARIABLE_REQUEST_ID)).thenReturn(firstRequestId, secondRequestId);

		// Act - two tasks executed in sequence on the same thread
		recordingWorker.execute(externalTaskMock, externalTaskServiceMock);
		recordingWorker.execute(externalTaskMock, externalTaskServiceMock);

		// Assert
		assertThat(observedRequestIds).containsExactly(firstRequestId, secondRequestId);
		assertThat(RequestId.get()).isNull();
	}

	@Test
	void executeCompletesTheTaskWithTheVariablesTheStepReturned() {
		worker.execute(externalTaskMock, externalTaskServiceMock);

		verify(externalTaskServiceMock).complete(externalTaskMock, Map.of("key", "value"));
		verifyNoInteractions(failureHandlerMock);
	}

	@Test
	void executeHandsAFailingStepToTheFailureHandlerAndClearsRequestId() {
		// Arrange
		final var requestId = UUID.randomUUID().toString();
		final var throwingWorker = new AbstractTaskWorker(processReportServiceMock, failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask) {
				throw new IllegalStateException("Boom");
			}
		};

		when(externalTaskMock.getVariable(Constants.PROCESS_VARIABLE_REQUEST_ID)).thenReturn(requestId);

		// Act - the engine is told about the failure, so nothing escapes to the task client
		throwingWorker.execute(externalTaskMock, externalTaskServiceMock);

		// Assert
		verify(failureHandlerMock).reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "IllegalStateException");
		verify(externalTaskServiceMock, never()).complete(any(), any());
		assertThat(RequestId.get()).isNull();
	}

	/** A retry may still pass; the failure handler logs the incident at error level if none does. */
	@Test
	void executeLogsAFailureThatIsRetriedAsAWarning() {
		final var throwingWorker = new AbstractTaskWorker(processReportServiceMock, failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask) {
				throw new IllegalStateException("Boom");
			}
		};
		final var logAppender = new ListAppender<ILoggingEvent>();
		logAppender.start();
		((Logger) LoggerFactory.getLogger(throwingWorker.getClass())).addAppender(logAppender);

		try {
			throwingWorker.execute(externalTaskMock, externalTaskServiceMock);
		} finally {
			((Logger) LoggerFactory.getLogger(throwingWorker.getClass())).detachAppender(logAppender);
		}

		assertThat(logAppender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
	}

	/**
	 * A client's message holds the URL it called, which can carry a personal number, so neither it nor the stack is logged.
	 */
	@Test
	void executeLogsAFailureWithoutTheExceptionsMessage() {
		final var throwingWorker = new AbstractTaskWorker(processReportServiceMock, failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask) {
				throw new IllegalStateException("GET /2281/financial-aid?personalNumber=199001011234 failed");
			}
		};
		final var logAppender = new ListAppender<ILoggingEvent>();
		logAppender.start();
		((Logger) LoggerFactory.getLogger(throwingWorker.getClass())).addAppender(logAppender);

		try {
			throwingWorker.execute(externalTaskMock, externalTaskServiceMock);
		} finally {
			((Logger) LoggerFactory.getLogger(throwingWorker.getClass())).detachAppender(logAppender);
		}

		assertThat(logAppender.list).singleElement().satisfies(event -> {
			assertThat(event.getFormattedMessage()).doesNotContain("199001011234").contains("java.lang.IllegalStateException");
			assertThat(event.getThrowableProxy()).isNull();
		});
	}

	@Test
	void executeLogsAFailureNoRetryCanFixAsAnError() {
		final var throwingWorker = new AbstractTaskWorker(processReportServiceMock, failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask) {
				throw new NonRetryableException("Not configured");
			}
		};
		final var logAppender = new ListAppender<ILoggingEvent>();
		logAppender.start();
		((Logger) LoggerFactory.getLogger(throwingWorker.getClass())).addAppender(logAppender);

		try {
			throwingWorker.execute(externalTaskMock, externalTaskServiceMock);
		} finally {
			((Logger) LoggerFactory.getLogger(throwingWorker.getClass())).detachAppender(logAppender);
		}

		assertThat(logAppender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.ERROR);
	}

	@Test
	void executeRaisesAnIncidentAtOnceForAFailureNoRetryCanFix() {
		final var throwingWorker = new AbstractTaskWorker(processReportServiceMock, failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask) {
				throw new NonRetryableException("Not configured");
			}
		};

		throwingWorker.execute(externalTaskMock, externalTaskServiceMock);

		verify(failureHandlerMock).raiseIncident(externalTaskServiceMock, externalTaskMock, "Not configured");
		verify(failureHandlerMock, never()).reportRetryableFailure(any(), any(), any());
		verify(externalTaskServiceMock, never()).complete(any(), any());
		assertThat(RequestId.get()).isNull();
	}

	@Test
	void getRequiredVariableAnswersTheValue() {
		when(externalTaskMock.getVariable("applicant")).thenReturn("party-id");

		assertThat(worker.getRequiredVariable(externalTaskMock, "applicant")).isEqualTo("party-id");
	}

	@Test
	void getRequiredVariableRaisesAnIncidentForAMissingVariable() {
		assertThatThrownBy(() -> worker.getRequiredVariable(externalTaskMock, "applicant"))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'applicant' is missing");
	}

	@Test
	void getRequiredVariableRaisesAnIncidentForAVariableThatIsNotAString() {
		when(externalTaskMock.getVariable("applicant")).thenReturn(42);

		assertThatThrownBy(() -> worker.getRequiredVariable(externalTaskMock, "applicant"))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'applicant' is not a string");
	}

	/** A blank value would only fail in the call it is sent to, and fail the same way on every retry. */
	@Test
	void getRequiredVariableRaisesAnIncidentForABlankVariable() {
		when(externalTaskMock.getVariable("applicant")).thenReturn(" ");

		assertThatThrownBy(() -> worker.getRequiredVariable(externalTaskMock, "applicant"))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'applicant' is missing or blank");
	}

	@Test
	void getOptionalVariableAnswersTheValue() {
		when(externalTaskMock.getVariable("coApplicant")).thenReturn("co-party-id");

		assertThat(worker.getOptionalVariable(externalTaskMock, "coApplicant")).isEqualTo("co-party-id");
	}

	@Test
	void getOptionalVariableAnswersNullForAMissingVariable() {
		assertThat(worker.getOptionalVariable(externalTaskMock, "coApplicant")).isNull();
	}

	@Test
	void getOptionalVariableRaisesAnIncidentForAVariableThatIsNotAString() {
		when(externalTaskMock.getVariable("coApplicant")).thenReturn(42);

		assertThatThrownBy(() -> worker.getOptionalVariable(externalTaskMock, "coApplicant"))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'coApplicant' is not a string");
	}

	@Test
	void getRequiredIntegerVariableAnswersTheValue() {
		when(externalTaskMock.getVariable("actualisationId")).thenReturn(4711);

		assertThat(worker.getRequiredIntegerVariable(externalTaskMock, "actualisationId")).isEqualTo(4711);
	}

	@Test
	void getRequiredIntegerVariableRaisesAnIncidentForAMissingVariable() {
		assertThatThrownBy(() -> worker.getRequiredIntegerVariable(externalTaskMock, "actualisationId"))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'actualisationId' is missing");
	}

	@Test
	void getRequiredIntegerVariableRaisesAnIncidentForAVariableThatIsNotAnInteger() {
		when(externalTaskMock.getVariable("actualisationId")).thenReturn("4711");

		assertThatThrownBy(() -> worker.getRequiredIntegerVariable(externalTaskMock, "actualisationId"))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'actualisationId' is not an integer");
	}

	@Test
	void getOptionalIntegerVariableAnswersTheValue() {
		when(externalTaskMock.getVariable("lifecareServiceId")).thenReturn(7700);

		assertThat(worker.getOptionalIntegerVariable(externalTaskMock, "lifecareServiceId")).isEqualTo(7700);
	}

	@Test
	void getOptionalIntegerVariableAnswersNullForAMissingVariable() {
		assertThat(worker.getOptionalIntegerVariable(externalTaskMock, "lifecareServiceId")).isNull();
	}

	@Test
	void getOptionalIntegerVariableRaisesAnIncidentForAVariableThatIsNotAnInteger() {
		when(externalTaskMock.getVariable("lifecareServiceId")).thenReturn(7700L);

		assertThatThrownBy(() -> worker.getOptionalIntegerVariable(externalTaskMock, "lifecareServiceId"))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'lifecareServiceId' is not an integer");
	}

	@Test
	void getErrandIdOrBusinessKeyPrefersTheVariable() {
		when(externalTaskMock.getVariable(Constants.PROCESS_VARIABLE_ERRAND_ID)).thenReturn("errand-id");

		assertThat(worker.getErrandIdOrBusinessKey(externalTaskMock)).isEqualTo("errand-id");
	}

	@Test
	void getErrandIdOrBusinessKeyFallsBackOnTheBusinessKey() {
		when(externalTaskMock.getBusinessKey()).thenReturn("business-key");

		assertThat(worker.getErrandIdOrBusinessKey(externalTaskMock)).isEqualTo("business-key");
	}

	@Test
	void getErrandIdOrBusinessKeyFallsBackOnTheBusinessKeyForABlankErrandId() {
		when(externalTaskMock.getVariable(Constants.PROCESS_VARIABLE_ERRAND_ID)).thenReturn(" ");
		when(externalTaskMock.getBusinessKey()).thenReturn("business-key");

		assertThat(worker.getErrandIdOrBusinessKey(externalTaskMock)).isEqualTo("business-key");
	}

	@Test
	void getErrandIdOrBusinessKeyRaisesAnIncidentWithNeither() {
		when(externalTaskMock.getVariable(Constants.PROCESS_VARIABLE_ERRAND_ID)).thenReturn(" ");
		when(externalTaskMock.getBusinessKey()).thenReturn(" ");

		assertThatThrownBy(() -> worker.getErrandIdOrBusinessKey(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'errandId' is missing or blank and the process has no business key");
	}

	/** A value of another type comes from the model, so no retry can fix it. */
	@Test
	void getErrandIdOrBusinessKeyRaisesAnIncidentForAnErrandIdThatIsNoString() {
		when(externalTaskMock.getVariable(Constants.PROCESS_VARIABLE_ERRAND_ID)).thenReturn(4711);

		assertThatThrownBy(() -> worker.getErrandIdOrBusinessKey(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'errandId' is not a string");
	}
}
