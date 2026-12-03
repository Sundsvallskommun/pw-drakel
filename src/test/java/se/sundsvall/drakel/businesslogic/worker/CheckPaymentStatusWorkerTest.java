package se.sundsvall.drakel.businesslogic.worker;

import java.time.YearMonth;
import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.service.PaymentStatusService;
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
	private PaymentStatusService paymentStatusServiceMock;

	@Mock
	private ExternalTask externalTaskMock;

	@InjectMocks
	private CheckPaymentStatusWorker worker;

	/** The models map no errandId for this step, so the errand is the business key. */
	@Test
	void handsBackThePaymentStatusOfTheErrandOfTheProcess() {
		mockVariablesWithoutErrandId("2026-11");
		when(paymentStatusServiceMock.checkPaymentStatus("2281", "FINANCIAL_ASSISTANCE", "errand-id", "party-id", YearMonth.of(2026, 11)))
			.thenReturn(new PaymentStatus(false, "1 av 2 kopplade utbetalningar är inte utbetalda i Lifecare ännu", true));

		assertThat(worker.executeBusinessLogic(externalTaskMock)).isEqualTo(Map.of(
			"paymentEffectuated", false,
			"paymentStatusDetail", "1 av 2 kopplade utbetalningar är inte utbetalda i Lifecare ännu",
			"paymentOverdue", true));
		verifyNoInteractions(failureHandlerMock);
	}

	@Test
	void handsBackAnEffectuatedPaymentWithAnEmptyDetail() {
		mockVariablesWithoutErrandId("2026-11");
		when(paymentStatusServiceMock.checkPaymentStatus("2281", "FINANCIAL_ASSISTANCE", "errand-id", "party-id", YearMonth.of(2026, 11)))
			.thenReturn(new PaymentStatus(true, "", false));

		assertThat(worker.executeBusinessLogic(externalTaskMock)).isEqualTo(Map.of(
			"paymentEffectuated", true,
			"paymentStatusDetail", "",
			"paymentOverdue", false));
	}

	@Test
	void raisesAnIncidentWhenTheApplicationMonthIsNoMonth() {
		mockVariablesWithoutErrandId("november");

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'applicationMonth' is not a month (yyyy-MM)");
		verifyNoInteractions(paymentStatusServiceMock);
	}

	private void mockVariablesWithoutErrandId(final String applicationMonth) {
		when(externalTaskMock.getVariable("errandId")).thenReturn(null);
		when(externalTaskMock.getBusinessKey()).thenReturn("errand-id");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn("FINANCIAL_ASSISTANCE");
		when(externalTaskMock.getVariable("applicant")).thenReturn("party-id");
		when(externalTaskMock.getVariable("applicationMonth")).thenReturn(applicationMonth);
	}

	@Test
	void raisesAnIncidentWithoutCallingLifecareWhenTheApplicantIsMissing() {
		when(externalTaskMock.getVariable("errandId")).thenReturn("errand-id");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn("2281");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn("FINANCIAL_ASSISTANCE");

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'applicant' is missing");
		verifyNoInteractions(paymentStatusServiceMock);
	}

	@Test
	void subscribesToItsOwnTopicWithALockCoveringItsCallsAndReports() {
		final var subscription = CheckPaymentStatusWorker.class.getAnnotation(ExternalTaskSubscription.class);

		assertThat(subscription.topicName()).isEqualTo("CheckPaymentStatusTask");
		assertThat(subscription.lockDuration()).isEqualTo(AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS);
	}
}
