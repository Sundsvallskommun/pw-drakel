package se.sundsvall.drakel.businesslogic.handler;

import java.util.Optional;
import org.camunda.bpm.client.exception.NotFoundException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.drakel.integration.messaging.MessagingIntegration;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;
import se.sundsvall.drakel.service.ProcessReportService;
import se.sundsvall.drakel.service.model.ProcessStateReport;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.LOG_TASK_GONE;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

/**
 * Reports a failed external task back to the engine and to care-management, and logs and alerts Slack on a failure
 * that becomes an incident. The description of the failure becomes the incident message once the retries are
 * exhausted, so it carries the attempt and the request id as well.
 */
@Component
public class FailureHandler {

	private static final Logger LOG = LoggerFactory.getLogger(FailureHandler.class);

	private static final String INCIDENT_MESSAGE = """
		Incident in %s
		Errand: %s
		Step: %s
		Municipality %s, namespace %s, process instance %s
		> %s""";
	private static final String UNKNOWN_ERRAND = "unknown";

	private static final String RETRIED_FAILURE = "%s. Attempt %d of %d, x-request-id %s";
	private static final String NOT_RETRIED_FAILURE = "%s. Attempt %d, not retried, x-request-id %s";

	private static final String ERROR_CODE_RETRY = "RETRY";
	private static final String ERROR_CODE_INCIDENT = "INCIDENT";

	private final int maxRetries;

	private final long retryTimeoutInMilliseconds;

	private final ProcessReportService processReportService;

	private final MessagingIntegration messagingIntegration;

	private final OperatonIntegration operatonIntegration;

	FailureHandler(
		final ProcessReportService processReportService,
		final MessagingIntegration messagingIntegration,
		final OperatonIntegration operatonIntegration,
		@Value("${camunda.worker.max.retries}") final int maxRetries,
		@Value("${camunda.worker.retry.timeout}") final long retryTimeoutInMilliseconds) {
		this.processReportService = processReportService;
		this.messagingIntegration = messagingIntegration;
		this.operatonIntegration = operatonIntegration;
		this.maxRetries = maxRetries;
		this.retryTimeoutInMilliseconds = retryTimeoutInMilliseconds;
	}

	public void reportRetryableFailure(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String description) {
		final var message = RETRIED_FAILURE.formatted(description, attemptOf(externalTask), maxRetries + 1, RequestId.get());
		reportFailure(externalTaskService, externalTask, message, retriesLeftAfterThisFailure(externalTask));
	}

	/** For a failure no retry can fix: the incident is raised at once, whatever retries remain. */
	public void raiseIncident(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String description) {
		final var message = NOT_RETRIED_FAILURE.formatted(description, attemptOf(externalTask), RequestId.get());
		reportFailure(externalTaskService, externalTask, message, 0);
	}

	/** Whether a failure now would raise the incident, so a step can settle for less instead of failing for good. */
	public boolean isLastAttempt(final ExternalTask externalTask) {
		return retriesLeftAfterThisFailure(externalTask) == 0;
	}

	/**
	 * Logs the incident when no retries remain, and reports the step RETRYING or FAILED. A task that is gone was taken away
	 * by a cancellation or deletion; there is no failure to log, and the instance's own state is reported. Any other
	 * failure to tell the engine is left to the client; the task runs again when its lock runs out.
	 */
	private void reportFailure(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String message, final int retries) {
		try {
			externalTaskService.handleFailure(externalTask.getId(),
				message, // errorMessage - surfaces as the incident message
				null, // errorDetails
				retries,
				retryTimeoutInMilliseconds);
		} catch (final NotFoundException e) {
			LOG.info(LOG_TASK_GONE, sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getProcessInstanceId()));
			processReportService.reportTaskGone(externalTask);
			return;
		}

		if (retries == 0) {
			LOG.error("Incident in task {} of process instance {}: {}", sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getProcessInstanceId()),
				sanitizeForLogging(message));
			processReportService.report(externalTask, ProcessStateReport.failed(ERROR_CODE_INCIDENT, message));
			sendIncidentAlert(externalTask, message);
			return;
		}
		processReportService.report(externalTask, ProcessStateReport.retrying(ERROR_CODE_RETRY, message));
	}

	/** Best effort. A failed alert is only logged, the incident is raised and reported regardless. */
	private void sendIncidentAlert(final ExternalTask externalTask, final String message) {
		final String municipalityId = externalTask.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID);
		try {
			messagingIntegration.sendSlack(municipalityId, INCIDENT_MESSAGE.formatted(
				externalTask.getProcessDefinitionKey(),
				getErrandIdOrBusinessKey(externalTask),
				getStepName(externalTask),
				municipalityId,
				externalTask.getVariable(PROCESS_VARIABLE_NAMESPACE),
				externalTask.getProcessInstanceId(),
				message));
		} catch (final Exception e) {
			LOG.error("Could not send the incident alert for task {} of process instance {}", sanitizeForLogging(externalTask.getId()),
				sanitizeForLogging(externalTask.getProcessInstanceId()), e);
		}
	}

	private static String getErrandIdOrBusinessKey(final ExternalTask externalTask) {
		return Optional.ofNullable(externalTask.getVariable(PROCESS_VARIABLE_ERRAND_ID))
			.map(String::valueOf)
			.filter(StringUtils::hasText)
			.or(() -> Optional.ofNullable(externalTask.getBusinessKey()).filter(StringUtils::hasText))
			.orElse(UNKNOWN_ERRAND);
	}

	/** The step's name in the model, or its id when the name cannot be read, so the alert goes out regardless. */
	private String getStepName(final ExternalTask externalTask) {
		try {
			return Optional.ofNullable(operatonIntegration.getActivityName(externalTask.getProcessDefinitionId(), externalTask.getActivityId()))
				.orElse(externalTask.getActivityId());
		} catch (final Exception e) {
			LOG.warn("Could not read the name of step {} of process instance {}", sanitizeForLogging(externalTask.getActivityId()),
				sanitizeForLogging(externalTask.getProcessInstanceId()), e);
			return externalTask.getActivityId();
		}
	}

	/**
	 * Retries is null before the first failure and then counts down from max.retries, so the attempt is max.retries -
	 * retries + 2. Clamped in case max.retries changed while the task was failing.
	 */
	private int attemptOf(final ExternalTask externalTask) {
		return Optional.ofNullable(externalTask.getRetries())
			.map(retries -> Math.clamp(maxRetries - retries + 2L, 1, maxRetries + 1))
			.orElse(1);
	}

	private int retriesLeftAfterThisFailure(final ExternalTask externalTask) {
		return Optional.ofNullable(externalTask.getRetries())
			.map(retries -> retries - 1)
			.orElse(maxRetries);
	}
}
