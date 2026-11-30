package se.sundsvall.drakel.businesslogic.worker;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.camunda.bpm.client.exception.NotFoundException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.exception.StepSkippedException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AbstractTaskWorkerFailureTest {

	private static final int MAX_RETRIES = 5;
	private static final long RETRY_TIMEOUT = 7000L;
	private static final String TASK_ID = "task-1";
	private static final String PROCESS_INSTANCE_ID = "process-instance-1";
	private static final String REQUEST_ID = "req-1";

	@Mock
	private ExternalTask externalTask;

	@Mock
	private ExternalTaskService externalTaskService;

	private final ListAppender<ILoggingEvent> failureHandlerLog = new ListAppender<>();
	private final ListAppender<ILoggingEvent> workerLog = new ListAppender<>();

	private class TestWorker extends AbstractTaskWorker {

		private final Supplier<Map<String, Object>> businessLogic;

		TestWorker(final Supplier<Map<String, Object>> businessLogic) {
			super(new FailureHandler(MAX_RETRIES, RETRY_TIMEOUT));
			this.businessLogic = businessLogic;
		}

		@Override
		protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
			return businessLogic.get();
		}
	}

	@BeforeEach
	void setUp() {
		lenient().when(externalTask.getId()).thenReturn(TASK_ID);
		lenient().when(externalTask.getProcessInstanceId()).thenReturn(PROCESS_INSTANCE_ID);
		lenient().when(externalTask.getVariable("requestId")).thenReturn(REQUEST_ID);
		attach(FailureHandler.class, failureHandlerLog);
		attach(TestWorker.class, workerLog);
	}

	@AfterEach
	void tearDown() {
		((Logger) LoggerFactory.getLogger(FailureHandler.class)).detachAppender(failureHandlerLog);
		((Logger) LoggerFactory.getLogger(TestWorker.class)).detachAppender(workerLog);
	}

	private static void attach(final Class<?> type, final ListAppender<ILoggingEvent> appender) {
		appender.start();
		((Logger) LoggerFactory.getLogger(type)).addAppender(appender);
	}

	private static Supplier<Map<String, Object>> throwing(final RuntimeException exception) {
		return () -> {
			throw exception;
		};
	}

	private List<ILoggingEvent> errorsFromFailureHandler() {
		return failureHandlerLog.list.stream().filter(event -> event.getLevel() == Level.ERROR).toList();
	}

	@Test
	void firstFailureGetsConfiguredRetriesMinusOneAndConfiguredTimeout() {
		when(externalTask.getRetries()).thenReturn(null);

		new TestWorker(throwing(new IllegalStateException("boom"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleFailure(TASK_ID, "boom. Attempt 1 of 5, x-request-id req-1", null, MAX_RETRIES - 1, RETRY_TIMEOUT);
		verifyNoMoreInteractions(externalTaskService);
		assertThat(errorsFromFailureHandler()).isEmpty();
	}

	@Test
	void failureWithTwoRetriesLeftReportsOneRetry() {
		when(externalTask.getRetries()).thenReturn(2);

		new TestWorker(throwing(new IllegalStateException("boom"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleFailure(TASK_ID, "boom. Attempt 4 of 5, x-request-id req-1", null, 1, RETRY_TIMEOUT);
		verifyNoMoreInteractions(externalTaskService);
		assertThat(errorsFromFailureHandler()).isEmpty();
	}

	@Test
	void failureWithOneRetryLeftReportsNoRetriesAndLogsIncident() {
		when(externalTask.getRetries()).thenReturn(1);

		new TestWorker(throwing(new IllegalStateException("boom"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleFailure(TASK_ID, "boom. Attempt 5 of 5, x-request-id req-1", null, 0, RETRY_TIMEOUT);
		verifyNoMoreInteractions(externalTaskService);
		assertThat(errorsFromFailureHandler())
			.extracting(ILoggingEvent::getFormattedMessage)
			.containsExactly("Incident in task task-1 of process instance process-instance-1, retries 0: boom. Attempt 5 of 5, x-request-id req-1");
	}

	@Test
	void failureMessageCarriesErrorTextAttemptAndRequestId() {
		when(externalTask.getRetries()).thenReturn(3);

		new TestWorker(throwing(new IllegalArgumentException("party not found"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleFailure(TASK_ID, "party not found. Attempt 3 of 5, x-request-id req-1", null, 2, RETRY_TIMEOUT);
		verifyNoMoreInteractions(externalTaskService);
	}

	@Test
	void nonRetryableFailureReportsNoRetriesAtOnceAndLogsIncident() {
		when(externalTask.getRetries()).thenReturn(3);

		new TestWorker(throwing(new NonRetryableException("missing configuration"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleFailure(TASK_ID, "missing configuration. Attempt 3, not retried, x-request-id req-1", null, 0, RETRY_TIMEOUT);
		verifyNoMoreInteractions(externalTaskService);
		assertThat(errorsFromFailureHandler())
			.extracting(ILoggingEvent::getFormattedMessage)
			.containsExactly("Incident in task task-1 of process instance process-instance-1, retries 0: missing configuration. Attempt 3, not retried, x-request-id req-1");
	}

	@Test
	void nonRetryableFailureOnFirstAttemptReportsNoRetries() {
		when(externalTask.getRetries()).thenReturn(null);

		new TestWorker(throwing(new NonRetryableException("missing configuration"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleFailure(TASK_ID, "missing configuration. Attempt 1, not retried, x-request-id req-1", null, 0, RETRY_TIMEOUT);
		verifyNoMoreInteractions(externalTaskService);
	}

	@Test
	void skippedStepThrowsBpmnErrorStepSkippedAndReportsNoFailure() {
		new TestWorker(throwing(new StepSkippedException("nothing to check this month"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleBpmnError(externalTask, "step_skipped", "nothing to check this month");
		verifyNoMoreInteractions(externalTaskService);
		assertThat(errorsFromFailureHandler()).isEmpty();
	}

	@Test
	void taskGoneAtCompletionIsLoggedAndNothingElseHappens() {
		doThrow(new NotFoundException("gone", null)).when(externalTaskService).complete(any(ExternalTask.class), anyMap());

		new TestWorker(() -> Map.of("done", true)).execute(externalTask, externalTaskService);

		verify(externalTaskService).complete(externalTask, Map.of("done", true));
		verifyNoMoreInteractions(externalTaskService);
		assertThat(workerLog.list)
			.extracting(ILoggingEvent::getLevel, ILoggingEvent::getFormattedMessage)
			.containsExactly(tuple(Level.INFO, "Task task-1 of process instance process-instance-1 is gone, it was cancelled or taken by another worker"));
		assertThat(failureHandlerLog.list).isEmpty();
	}

	@Test
	void taskGoneWhenReportingFailureIsLoggedAndNothingElseHappens() {
		when(externalTask.getRetries()).thenReturn(3);
		doThrow(new NotFoundException("gone", null)).when(externalTaskService).handleFailure(anyString(), anyString(), isNull(), anyInt(), anyLong());

		new TestWorker(throwing(new IllegalStateException("careM is down"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleFailure(TASK_ID, "careM is down. Attempt 3 of 5, x-request-id req-1", null, 2, RETRY_TIMEOUT);
		verifyNoMoreInteractions(externalTaskService);
		assertTaskGoneLogged();
	}

	@Test
	void taskGoneWhenReportingIncidentIsLoggedAndNothingElseHappens() {
		when(externalTask.getRetries()).thenReturn(3);
		doThrow(new NotFoundException("gone", null)).when(externalTaskService).handleFailure(anyString(), anyString(), isNull(), anyInt(), anyLong());

		new TestWorker(throwing(new NonRetryableException("errandId is missing"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleFailure(TASK_ID, "errandId is missing. Attempt 3, not retried, x-request-id req-1", null, 0, RETRY_TIMEOUT);
		verifyNoMoreInteractions(externalTaskService);
		assertTaskGoneLogged();
		assertThat(errorsFromFailureHandler()).isEmpty();
	}

	@Test
	void taskGoneWhenReportingSkippedStepIsLoggedAndNothingElseHappens() {
		doThrow(new NotFoundException("gone", null)).when(externalTaskService).handleBpmnError(any(ExternalTask.class), anyString(), anyString());

		new TestWorker(throwing(new StepSkippedException("nothing to check this month"))).execute(externalTask, externalTaskService);

		verify(externalTaskService).handleBpmnError(externalTask, "step_skipped", "nothing to check this month");
		verifyNoMoreInteractions(externalTaskService);
		assertTaskGoneLogged();
	}

	private void assertTaskGoneLogged() {
		assertThat(workerLog.list)
			.extracting(ILoggingEvent::getLevel, ILoggingEvent::getFormattedMessage)
			.containsExactly(tuple(Level.INFO, "Task task-1 of process instance process-instance-1 is gone, it was cancelled or taken by another worker"));
	}
}
