package se.sundsvall.drakel.businesslogic.worker;

import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.service.ErrandService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@ExtendWith(MockitoExtension.class)
class CreateErrandNotificationWorkerTest {

	@Mock
	private FailureHandler failureHandlerMock;

	@Mock
	private ErrandService errandServiceMock;

	@Mock
	private ExternalTask externalTaskMock;

	@Mock
	private ExternalTaskService externalTaskServiceMock;

	@InjectMocks
	private CreateErrandNotificationWorker worker;

	@Test
	void notifiesTheCaseworkerOfTheErrandWithTheTextsOfTheStep() {
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_ERRAND_ID)).thenReturn("errand-id");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn("FINANCIAL_ASSISTANCE");
		when(externalTaskMock.getVariable("notificationDescription")).thenReturn("Utbetalning dröjer");
		when(externalTaskMock.getVariable("notificationContent")).thenReturn("Kontrollera utbetalningen");
		when(externalTaskMock.getVariable("notificationSubType")).thenReturn("ERRAND");

		assertThat(worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock)).isEmpty();

		verify(errandServiceMock).notifyAssignedCaseworker("2281", "FINANCIAL_ASSISTANCE", "errand-id", "Utbetalning dröjer", "Kontrollera utbetalningen", "ERRAND");
		verifyNoInteractions(failureHandlerMock);
	}

	@Test
	void takesTheErrandOfTheProcessWhenTheStepMapsNone() {
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_ERRAND_ID)).thenReturn(null);
		when(externalTaskMock.getBusinessKey()).thenReturn("errand-id");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn("FINANCIAL_ASSISTANCE");
		when(externalTaskMock.getVariable("notificationDescription")).thenReturn("Utbetalning dröjer");

		worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock);

		verify(errandServiceMock).notifyAssignedCaseworker("2281", "FINANCIAL_ASSISTANCE", "errand-id", "Utbetalning dröjer", null, null);
	}

	@Test
	void raisesAnIncidentWithoutCallingCareManagementWhenTheDescriptionIsMissing() {
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_ERRAND_ID)).thenReturn("errand-id");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn("FINANCIAL_ASSISTANCE");

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'notificationDescription' is missing");
		verifyNoInteractions(errandServiceMock);
	}

	@Test
	void subscribesToItsOwnTopicWithTheLockThatCoversTheTimeouts() {
		final var subscription = CreateErrandNotificationWorker.class.getAnnotation(ExternalTaskSubscription.class);

		assertThat(subscription.topicName()).isEqualTo("CreateErrandNotificationTask");
		assertThat(subscription.lockDuration()).isEqualTo(AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS);
	}
}
