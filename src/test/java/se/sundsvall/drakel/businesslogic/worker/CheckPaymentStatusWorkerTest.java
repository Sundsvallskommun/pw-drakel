package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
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
import se.sundsvall.drakel.service.FinancialAssistanceService;
import se.sundsvall.drakel.service.model.PaymentStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@ExtendWith(MockitoExtension.class)
class CheckPaymentStatusWorkerTest {

	@Mock
	private FailureHandler failureHandlerMock;

	@Mock
	private FinancialAssistanceService financialAssistanceServiceMock;

	@Mock
	private ExternalTask externalTaskMock;

	@Mock
	private ExternalTaskService externalTaskServiceMock;

	@InjectMocks
	private CheckPaymentStatusWorker worker;

	/** The models map no errandId for this step, so the errand is the business key. */
	@Test
	void handsBackThePaymentStatusOfTheErrandOfTheProcess() {
		when(externalTaskMock.getVariable("errandId")).thenReturn(null);
		when(externalTaskMock.getBusinessKey()).thenReturn("errand-id");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn("FINANCIAL_ASSISTANCE");
		when(externalTaskMock.getVariable("applicant")).thenReturn("party-id");
		when(externalTaskMock.getVariable("applicationMonth")).thenReturn("2026-11");
		when(financialAssistanceServiceMock.checkPaymentStatus("2281", "FINANCIAL_ASSISTANCE", "errand-id", "party-id", "2026-11"))
			.thenReturn(new PaymentStatus(false, "1 av 2 utbetalningar gjorda", true));

		assertThat(worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock)).isEqualTo(Map.of(
			"paymentEffectuated", false,
			"paymentStatusDetail", "1 av 2 utbetalningar gjorda",
			"paymentOverdue", true));
		verifyNoInteractions(failureHandlerMock);
	}

	@Test
	void raisesAnIncidentWithoutCallingCareManagementWhenTheApplicantIsMissing() {
		when(externalTaskMock.getVariable("errandId")).thenReturn("errand-id");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn("FINANCIAL_ASSISTANCE");

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'applicant' is missing");
		verifyNoInteractions(financialAssistanceServiceMock);
	}

	@Test
	void subscribesToItsOwnTopicWithTheDefaultLock() {
		final var subscription = CheckPaymentStatusWorker.class.getAnnotation(ExternalTaskSubscription.class);

		assertThat(subscription.topicName()).isEqualTo("CheckPaymentStatusTask");
		assertThat(subscription.lockDuration()).isEqualTo(ExternalTaskSubscription.LONG_NULL_VALUE);
	}
}
