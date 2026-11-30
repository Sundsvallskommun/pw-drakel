package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.service.FinancialAssistanceService;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

/** Reads only, so the client's default lock is enough. */
@Component
@ExternalTaskSubscription(topicName = "CheckPaymentStatusTask")
public class CheckPaymentStatusWorker extends AbstractTaskWorker {

	static final String PROCESS_VARIABLE_APPLICANT = "applicant";
	static final String PROCESS_VARIABLE_APPLICATION_MONTH = "applicationMonth";
	static final String PROCESS_VARIABLE_PAYMENT_EFFECTUATED = "paymentEffectuated";
	static final String PROCESS_VARIABLE_PAYMENT_STATUS_DETAIL = "paymentStatusDetail";
	static final String PROCESS_VARIABLE_PAYMENT_OVERDUE = "paymentOverdue";

	private final FinancialAssistanceService financialAssistanceService;

	CheckPaymentStatusWorker(final FailureHandler failureHandler, final FinancialAssistanceService financialAssistanceService) {
		super(failureHandler);
		this.financialAssistanceService = financialAssistanceService;
	}

	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		final var errandId = getErrandIdOrBusinessKey(externalTask);
		final var paymentStatus = financialAssistanceService.checkPaymentStatus(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICANT),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICATION_MONTH));

		logInfo("Payment status of errand {} read (effectuated: {}, overdue: {}, detail: {})", sanitizeForLogging(errandId), paymentStatus.effectuated(),
			paymentStatus.overdue(), sanitizeForLogging(paymentStatus.detail()));

		return Map.of(
			PROCESS_VARIABLE_PAYMENT_EFFECTUATED, paymentStatus.effectuated(),
			PROCESS_VARIABLE_PAYMENT_STATUS_DETAIL, paymentStatus.detail(),
			PROCESS_VARIABLE_PAYMENT_OVERDUE, paymentStatus.overdue());
	}
}
