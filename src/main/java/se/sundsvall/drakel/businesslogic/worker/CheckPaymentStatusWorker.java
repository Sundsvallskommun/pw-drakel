package se.sundsvall.drakel.businesslogic.worker;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.service.PaymentStatusService;
import se.sundsvall.drakel.service.ProcessReportService;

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

	private final PaymentStatusService paymentStatusService;

	CheckPaymentStatusWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final PaymentStatusService paymentStatusService) {
		super(processReportService, failureHandler);
		this.paymentStatusService = paymentStatusService;
	}

	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask) {
		final var errandId = getErrandIdOrBusinessKey(externalTask);
		final var paymentStatus = paymentStatusService.checkPaymentStatus(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICANT),
			toApplicationMonth(getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICATION_MONTH)));

		// The detail is one of the service's own status texts, with counts and months only.
		logInfo("Payment status of errand {} read (effectuated: {}, overdue: {}, detail: {})", sanitizeForLogging(errandId), paymentStatus.effectuated(), paymentStatus.overdue(),
			paymentStatus.detail());

		return Map.of(
			PROCESS_VARIABLE_PAYMENT_EFFECTUATED, paymentStatus.effectuated(),
			PROCESS_VARIABLE_PAYMENT_STATUS_DETAIL, paymentStatus.detail(),
			PROCESS_VARIABLE_PAYMENT_OVERDUE, paymentStatus.overdue());
	}

	private static YearMonth toApplicationMonth(final String applicationMonth) {
		try {
			return YearMonth.parse(applicationMonth);
		} catch (final DateTimeParseException e) {
			throw new NonRetryableException("Process variable '%s' is not a month (yyyy-MM)".formatted(PROCESS_VARIABLE_APPLICATION_MONTH), e);
		}
	}
}
