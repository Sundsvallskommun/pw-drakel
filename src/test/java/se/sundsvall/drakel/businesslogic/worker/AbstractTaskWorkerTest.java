package se.sundsvall.drakel.businesslogic.worker;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import org.camunda.bpm.client.exception.NotFoundException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.drakel.Constants;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.exception.StepSkippedException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AbstractTaskWorkerTest {

	private static class Worker extends AbstractTaskWorker {

		Worker(FailureHandler failureHandler) {
			super(failureHandler);
		}

		@Override
		public Map<String, Object> executeBusinessLogic(ExternalTask externalTask, ExternalTaskService externalTaskService) {
			return Map.of("key", "value");
		}
	}

	@Mock
	private ExternalTask externalTaskMock;

	@Mock
	private ExternalTaskService externalTaskServiceMock;

	@Mock
	private FailureHandler failureHandlerMock;

	@InjectMocks
	private Worker worker;

	@BeforeEach
	void clearRequestId() {
		// Guard against request id state leaking in from another test on this thread
		for (var i = 0; (i < 10) && (RequestId.get() != null); i++) {
			RequestId.reset();
		}
	}

	@Test
	void readsMunicipalityNamespaceAndErrandFromTheTask() {
		// Setup
		final var municipalityId = "2281";
		final var namespace = "FINANCIAL_ASSISTANCE";
		final var errandId = UUID.randomUUID().toString();

		// Mock
		when(externalTaskMock.getVariable(Constants.PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn(municipalityId);
		when(externalTaskMock.getVariable(Constants.PROCESS_VARIABLE_NAMESPACE)).thenReturn(namespace);
		when(externalTaskMock.getVariable(Constants.PROCESS_VARIABLE_ERRAND_ID)).thenReturn(errandId);

		// Act and assert
		assertThat(worker.getMunicipalityId(externalTaskMock)).isEqualTo(municipalityId);
		assertThat(worker.getNamespace(externalTaskMock)).isEqualTo(namespace);
		assertThat(worker.getErrandId(externalTaskMock)).isEqualTo(errandId);
	}

	/** A task that is gone was taken away by a cancellation; that is no failure and nothing to retry. */
	@Test
	void leavesATaskThatIsGoneWithoutAFailure() {
		doThrow(new NotFoundException("gone", null)).when(externalTaskServiceMock).complete(any(), any());

		assertThatNoException().isThrownBy(() -> worker.execute(externalTaskMock, externalTaskServiceMock));

		verifyNoInteractions(failureHandlerMock);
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

		final var recordingWorker = new AbstractTaskWorker(failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask, ExternalTaskService externalTaskService) {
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
		final var throwingWorker = new AbstractTaskWorker(failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask, ExternalTaskService externalTaskService) {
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

	@Test
	void executeRaisesAnIncidentAtOnceForAFailureNoRetryCanFix() {
		final var throwingWorker = new AbstractTaskWorker(failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask, ExternalTaskService externalTaskService) {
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
	void aSkippedStepIsTakenPastWithoutCompleting() {
		final var skippingWorker = new AbstractTaskWorker(failureHandlerMock) {
			@Override
			protected Map<String, Object> executeBusinessLogic(ExternalTask externalTask, ExternalTaskService externalTaskService) {
				throw new StepSkippedException("Nothing to do");
			}
		};

		skippingWorker.execute(externalTaskMock, externalTaskServiceMock);

		verify(failureHandlerMock).skipStep(externalTaskServiceMock, externalTaskMock, "Nothing to do");
		verify(externalTaskServiceMock, never()).complete(any(), any());
		verify(failureHandlerMock, never()).reportRetryableFailure(any(), any(), any());
		verify(failureHandlerMock, never()).raiseIncident(any(), any(), any());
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
	void getErrandIdOrBusinessKeyRaisesAnIncidentWithNeither() {
		when(externalTaskMock.getBusinessKey()).thenReturn(" ");

		assertThatThrownBy(() -> worker.getErrandIdOrBusinessKey(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'errandId' is missing and the process has no business key");
	}
}
