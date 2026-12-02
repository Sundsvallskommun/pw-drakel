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
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.drakel.Application;
import se.sundsvall.drakel.integration.messaging.MessagingIntegration;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;
import se.sundsvall.drakel.service.ProcessReportService;
import se.sundsvall.drakel.service.model.ProcessStateReport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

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

	@MockitoBean
	private ProcessReportService processReportServiceMock;

	@MockitoBean
	private MessagingIntegration messagingIntegrationMock;

	@MockitoBean
	private OperatonIntegration operatonIntegrationMock;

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
		verify(processReportServiceMock).report(externalTaskMock,
			ProcessStateReport.failed("INCIDENT", "CareManagement is down. Attempt 4 of 4, x-request-id request-id"));
	}

	@Test
	void alertsSlackWhenTheLastRetryFails() {
		when(externalTaskMock.getId()).thenReturn(UUID.randomUUID().toString());
		when(externalTaskMock.getRetries()).thenReturn(1);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn("FINANCIAL_ASSISTANCE");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_ERRAND_ID)).thenReturn("errand-id");
		when(externalTaskMock.getProcessDefinitionKey()).thenReturn("rakel-ekonomiskt-bistand-nyansokan");
		when(externalTaskMock.getProcessDefinitionId()).thenReturn("definition-id");
		when(externalTaskMock.getActivityId()).thenReturn("check_payment_status");
		when(externalTaskMock.getProcessInstanceId()).thenReturn("instance-id");
		when(operatonIntegrationMock.getActivityName("definition-id", "check_payment_status")).thenReturn("Read the payment status");

		failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "CareManagement is down");

		verify(messagingIntegrationMock).sendSlack("2281", """
			Incident in rakel-ekonomiskt-bistand-nyansokan
			Errand: errand-id
			Step: Read the payment status
			Municipality 2281, namespace FINANCIAL_ASSISTANCE, process instance instance-id
			> CareManagement is down. Attempt 4 of 4, x-request-id request-id""");
	}

	@Test
	void namesTheStepByItsIdWhenItHasNoName() {
		when(externalTaskMock.getId()).thenReturn(UUID.randomUUID().toString());
		when(externalTaskMock.getRetries()).thenReturn(1);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getProcessDefinitionId()).thenReturn("definition-id");
		when(externalTaskMock.getActivityId()).thenReturn("check_payment_status");

		failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message");

		verify(messagingIntegrationMock).sendSlack(eq("2281"), contains("\nStep: check_payment_status\n"));
	}

	@Test
	void alertsWithTheStepIdWhenTheNameCannotBeRead() {
		when(externalTaskMock.getId()).thenReturn(UUID.randomUUID().toString());
		when(externalTaskMock.getRetries()).thenReturn(1);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getProcessDefinitionId()).thenReturn("definition-id");
		when(externalTaskMock.getActivityId()).thenReturn("check_payment_status");
		when(operatonIntegrationMock.getActivityName("definition-id", "check_payment_status")).thenThrow(new IllegalStateException("Operaton is down"));

		failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message");

		verify(messagingIntegrationMock).sendSlack(eq("2281"), contains("\nStep: check_payment_status\n"));
	}

	@Test
	void namesTheErrandByTheBusinessKeyWhenTheVariableIsMissing() {
		when(externalTaskMock.getId()).thenReturn(UUID.randomUUID().toString());
		when(externalTaskMock.getRetries()).thenReturn(1);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getBusinessKey()).thenReturn("business-key");

		failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message");

		verify(messagingIntegrationMock).sendSlack(eq("2281"), contains("\nErrand: business-key\n"));
	}

	@Test
	void namesTheErrandUnknownWhenNeitherVariableNorBusinessKeyIsSet() {
		when(externalTaskMock.getId()).thenReturn(UUID.randomUUID().toString());
		when(externalTaskMock.getRetries()).thenReturn(1);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_ERRAND_ID)).thenReturn(" ");

		failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message");

		verify(messagingIntegrationMock).sendSlack(eq("2281"), contains("\nErrand: unknown\n"));
	}

	@Test
	void raiseIncidentRaisesTheIncidentAndAlertsOnTheFirstAttempt() {
		final var id = UUID.randomUUID().toString();
		final var message = "Errand has no municipality id";
		final var expected = message + ". Attempt 1, not retried, x-request-id request-id";
		when(externalTaskMock.getId()).thenReturn(id);
		when(externalTaskMock.getRetries()).thenReturn(null);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");

		failureHandler.raiseIncident(externalTaskServiceMock, externalTaskMock, message);

		verify(externalTaskServiceMock).handleFailure(id, expected, null, 0, EXPECTED_RETRY_TIMEOUT_IN_MILLISECONDS);
		assertThat(logAppender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.ERROR);
		verify(processReportServiceMock).report(externalTaskMock, ProcessStateReport.failed("INCIDENT", expected));
		verify(messagingIntegrationMock).sendSlack(eq("2281"), contains(expected));
	}

	@Test
	void logsNoIncidentWhileRetriesRemain() {
		when(externalTaskMock.getId()).thenReturn(UUID.randomUUID().toString());
		when(externalTaskMock.getRetries()).thenReturn(2);

		failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message");

		assertThat(logAppender.list).isEmpty();
		verify(processReportServiceMock).report(externalTaskMock, ProcessStateReport.retrying("RETRY", "message. Attempt 3 of 4, x-request-id request-id"));
		verifyNoInteractions(messagingIntegrationMock);
	}

	@Test
	void reportsTheIncidentEvenWhenTheAlertFails() {
		final var id = UUID.randomUUID().toString();
		final var expected = "message. Attempt 4 of 4, x-request-id request-id";
		when(externalTaskMock.getId()).thenReturn(id);
		when(externalTaskMock.getRetries()).thenReturn(1);
		doThrow(new ClientProblem(HttpStatus.BAD_GATEWAY, "Bad Gateway")).when(messagingIntegrationMock).sendSlack(any(), any());

		assertThatNoException().isThrownBy(() -> failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message"));

		verify(externalTaskServiceMock).handleFailure(id, expected, null, 0, EXPECTED_RETRY_TIMEOUT_IN_MILLISECONDS);
		verify(processReportServiceMock).report(externalTaskMock, ProcessStateReport.failed("INCIDENT", expected));
		assertThat(logAppender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.ERROR, Level.ERROR);
	}

	/** A task that is gone was taken away by a cancellation, so there is no failure to log, only the instance's state. */
	@Test
	void leavesATaskThatIsGoneWithoutLoggingAnIncident() {
		final var id = UUID.randomUUID().toString();
		when(externalTaskMock.getId()).thenReturn(id);
		when(externalTaskMock.getRetries()).thenReturn(1);
		doThrow(mock(NotFoundException.class)).when(externalTaskServiceMock).handleFailure(eq(id), anyString(), eq(null), eq(0), eq(EXPECTED_RETRY_TIMEOUT_IN_MILLISECONDS));

		assertThatNoException().isThrownBy(() -> failureHandler.reportRetryableFailure(externalTaskServiceMock, externalTaskMock, "message"));

		assertThat(logAppender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.INFO);
		verify(processReportServiceMock).reportTaskGone(externalTaskMock);
		verifyNoMoreInteractions(processReportServiceMock);
		verifyNoInteractions(messagingIntegrationMock);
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
		verifyNoInteractions(processReportServiceMock, messagingIntegrationMock);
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
