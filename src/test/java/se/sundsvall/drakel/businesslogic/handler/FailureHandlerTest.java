package se.sundsvall.drakel.businesslogic.handler;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.UUID;
import org.camunda.bpm.client.exception.NotFoundException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.drakel.Application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.businesslogic.handler.FailureHandler.BPMN_ERROR_STEP_SKIPPED;

@SpringBootTest(classes = Application.class)
@ActiveProfiles("junit")
class FailureHandlerTest {

	private static final long EXPECTED_RETRY_TIMEOUT_IN_MILLISECONDS = 10_000;

	private final ListAppender<ILoggingEvent> logAppender = new ListAppender<>();

	@Autowired
	private FailureHandler failureHandler;

	@MockitoBean
	private ExternalTaskService externalTaskServiceMock;

	@MockitoBean
	private ExternalTask externalTaskMock;

	@BeforeEach
	void setUp() {
		RequestId.init("request-id");
		logAppender.start();
		((Logger) LoggerFactory.getLogger(FailureHandler.class)).addAppender(logAppender);
	}

	@AfterEach
	void tearDown() {
		RequestId.reset();
		((Logger) LoggerFactory.getLogger(FailureHandler.class)).detachAppender(logAppender);
	}

	@Test
	void logsTheIncidentWhenTheLastRetryFails() {
		when(externalTaskMock.getId()).thenReturn("task-id");
		when(externalTaskMock.getRetries()).thenReturn(1);
		when(externalTaskMock.getProcessInstanceId()).thenReturn("instance-id");

		failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "CareManagement is down");

		assertThat(logAppender.list)
			.extracting(ILoggingEvent::getLevel, ILoggingEvent::getFormattedMessage)
			.containsExactly(tuple(Level.ERROR,
				"Incident in task task-id of process instance instance-id: CareManagement is down. Attempt 4 of 4, x-request-id request-id"));
	}

	@Test
	void raiseIncidentRaisesTheIncidentOnTheFirstAttempt() {
		final var id = UUID.randomUUID().toString();
		final var message = "Errand has no municipality id";
		final var expected = message + ". Attempt 1, not retried, x-request-id request-id";
		when(externalTaskMock.getId()).thenReturn(id);
		when(externalTaskMock.getRetries()).thenReturn(null);

		failureHandler.raiseIncident(externalTaskServiceMock, externalTaskMock, message);

		verify(externalTaskServiceMock).handleFailure(id, expected, null, 0, EXPECTED_RETRY_TIMEOUT_IN_MILLISECONDS);
		assertThat(logAppender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.ERROR);
	}

	@Test
	void logsNoIncidentWhileRetriesRemain() {
		when(externalTaskMock.getId()).thenReturn(UUID.randomUUID().toString());
		when(externalTaskMock.getRetries()).thenReturn(2);

		failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message");

		assertThat(logAppender.list).isEmpty();
	}

	/** A task that is gone was taken away by a cancellation, so there is no failure to log. */
	@Test
	void leavesATaskThatIsGoneWithoutLoggingAnIncident() {
		final var id = UUID.randomUUID().toString();
		when(externalTaskMock.getId()).thenReturn(id);
		when(externalTaskMock.getRetries()).thenReturn(1);
		doThrow(mock(NotFoundException.class)).when(externalTaskServiceMock).handleFailure(eq(id), anyString(), eq(null), eq(0), eq(EXPECTED_RETRY_TIMEOUT_IN_MILLISECONDS));

		assertThatNoException().isThrownBy(() -> failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message"));

		assertThat(logAppender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.INFO);
	}

	@Test
	void doesNotLogAnIncidentTheEngineWasNotToldAbout() {
		final var id = UUID.randomUUID().toString();
		when(externalTaskMock.getId()).thenReturn(id);
		when(externalTaskMock.getRetries()).thenReturn(1);
		doThrow(new IllegalStateException("Lock expired")).when(externalTaskServiceMock).handleFailure(eq(id), anyString(), eq(null), eq(0), eq(EXPECTED_RETRY_TIMEOUT_IN_MILLISECONDS));

		assertThatThrownBy(() -> failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message"))
			.isInstanceOf(IllegalStateException.class);

		assertThat(logAppender.list).isEmpty();
	}

	/** The engine holds no retries before the first failure, and the retries left after each one. */
	@ParameterizedTest
	@CsvSource(nullValues = "null", value = {
		"null, 1, 3",
		"3, 2, 2",
		"2, 3, 1",
		"1, 4, 0",
		"9, 1, 8",
	})
	void countsTheAttempts(final Integer retries, final int attempt, final int retriesLeft) {
		final var id = UUID.randomUUID().toString();
		final var expected = "message. Attempt %d of 4, x-request-id request-id".formatted(attempt);
		when(externalTaskMock.getId()).thenReturn(id);
		when(externalTaskMock.getRetries()).thenReturn(retries);

		failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message");

		verify(externalTaskServiceMock).handleFailure(id, expected, null, retriesLeft, EXPECTED_RETRY_TIMEOUT_IN_MILLISECONDS);
		verifyNoMoreInteractions(externalTaskServiceMock);
	}

	@Test
	void skipStepTakesTheProcessPastTheStep() {
		final var expected = "Errand has no co-applicant, x-request-id request-id";

		assertThat(failureHandler.skipStep(externalTaskServiceMock, externalTaskMock, "Errand has no co-applicant")).isTrue();

		verify(externalTaskServiceMock).handleBpmnError(externalTaskMock, BPMN_ERROR_STEP_SKIPPED, expected);
		verify(externalTaskServiceMock, never()).handleFailure(nullable(String.class), any(), any(), anyInt(), anyLong());
		assertThat(logAppender.list).isEmpty();
	}

	@Test
	void skipStepLeavesATaskThatIsGone() {
		doThrow(mock(NotFoundException.class)).when(externalTaskServiceMock).handleBpmnError(eq(externalTaskMock), eq(BPMN_ERROR_STEP_SKIPPED), anyString());

		assertThat(failureHandler.skipStep(externalTaskServiceMock, externalTaskMock, "message")).isFalse();

		assertThat(logAppender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.INFO);
	}

	/** With three new attempts the fourth run is the last: its failure leaves no retry. */
	@ParameterizedTest
	@CsvSource(nullValues = "null", value = {
		"null, false",
		"3, false",
		"2, false",
		"1, true",
	})
	void isLastAttemptWhenAFailureWouldLeaveNoRetry(final Integer retries, final boolean lastAttempt) {
		when(externalTaskMock.getRetries()).thenReturn(retries);

		assertThat(failureHandler.isLastAttempt(externalTaskMock)).isEqualTo(lastAttempt);
	}
}
