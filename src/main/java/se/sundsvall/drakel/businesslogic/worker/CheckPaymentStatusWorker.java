package se.sundsvall.drakel.businesslogic.worker;

import generated.se.sundsvall.caremanagement.PaymentStatusResponse;
import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.service.FinancialAssistanceService;
import se.sundsvall.drakel.service.ProcessReportService;

import static java.lang.Boolean.TRUE;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICATION_MONTH;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@Component
@ExternalTaskSubscription(topicName = "CheckPaymentStatusTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class CheckPaymentStatusWorker extends AbstractTaskWorker {

	static final String PROCESS_VARIABLE_PAYMENT_EFFECTUATED = "paymentEffectuated";
	static final String PROCESS_VARIABLE_PAYMENT_STATUS_DETAIL = "paymentStatusDetail";
	static final String PROCESS_VARIABLE_PAYMENT_OVERDUE = "paymentOverdue";

	private final FinancialAssistanceService financialAssistanceService;

	CheckPaymentStatusWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final FinancialAssistanceService financialAssistanceService) {
		super(processReportService, failureHandler);
		this.financialAssistanceService = financialAssistanceService;
	}

	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask) {
		final var errandId = getErrandIdOrBusinessKey(externalTask);
		final var paymentStatus = financialAssistanceService.checkPaymentStatus(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICANT),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICATION_MONTH));

		// What care-management leaves out counts as not paid, not overdue, nothing to add.
		final var effectuated = paymentStatus.map(PaymentStatusResponse::getEffectuated).map(TRUE::equals).orElse(false);
		final var detail = paymentStatus.map(PaymentStatusResponse::getDetail).orElse("");
		final var overdue = paymentStatus.map(PaymentStatusResponse::getOverdue).map(TRUE::equals).orElse(false);

		// The detail is one of care-management's own status texts, with counts and months only.
		logInfo("Payment status of errand {} read (effectuated: {}, overdue: {}, detail: {})", sanitizeForLogging(errandId), effectuated, overdue, sanitizeForLogging(detail));

		return Map.of(
			PROCESS_VARIABLE_PAYMENT_EFFECTUATED, effectuated,
			PROCESS_VARIABLE_PAYMENT_STATUS_DETAIL, detail,
			PROCESS_VARIABLE_PAYMENT_OVERDUE, overdue);
	}
}
