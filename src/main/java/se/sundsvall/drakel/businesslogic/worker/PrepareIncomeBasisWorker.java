package se.sundsvall.drakel.businesslogic.worker;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.service.IncomeBasisService;
import se.sundsvall.drakel.service.ProcessReportService;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICATION_MONTH;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_CO_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_FROM_DATE;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_TO_DATE;

/**
 * Prepares the income basis of a renewal. Writes no agency data to the process, since the engine cannot store it and
 * should not keep it; only ssbtekError, which the daily loop branches on.
 */
@Component
@ExternalTaskSubscription(topicName = "PrepareIncomeBasisTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class PrepareIncomeBasisWorker extends AbstractTaskWorker {

	static final String PROCESS_VARIABLE_SSBTEK_ERROR = "ssbtekError";

	private final IncomeBasisService incomeBasisService;

	PrepareIncomeBasisWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final IncomeBasisService incomeBasisService) {
		super(processReportService, failureHandler);
		this.incomeBasisService = incomeBasisService;
	}

	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask) {
		// The errand is required: the calculation is prepared on it, so it must be the errand the model maps, not a fallback.
		final var errandId = getRequiredVariable(externalTask, PROCESS_VARIABLE_ERRAND_ID);
		// On the last attempt an unreadable SSBTEK is prepared as a read failure instead of raising an incident.
		final var lastAttempt = failureHandler.isLastAttempt(externalTask);
		final var ssbtekError = incomeBasisService.prepareIncomeBasis(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICANT),
			getOptionalVariable(externalTask, PROCESS_VARIABLE_CO_APPLICANT),
			toApplicationMonth(getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICATION_MONTH)),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_FROM_DATE),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_TO_DATE),
			lastAttempt);

		logInfo("Income basis of errand {} prepared (SSBTEK error: {})", sanitizeForLogging(errandId), ssbtekError);

		return Map.of(PROCESS_VARIABLE_SSBTEK_ERROR, ssbtekError);
	}

	/** A month that cannot be read comes from the model, so no retry can fix it. */
	private static YearMonth toApplicationMonth(final String applicationMonth) {
		try {
			return YearMonth.parse(applicationMonth);
		} catch (final DateTimeParseException e) {
			throw new NonRetryableException("Process variable '%s' is not a year and month: %s".formatted(PROCESS_VARIABLE_APPLICATION_MONTH, applicationMonth), e);
		}
	}
}
