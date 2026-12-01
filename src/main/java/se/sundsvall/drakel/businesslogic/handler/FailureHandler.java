package se.sundsvall.drakel.businesslogic.handler;

import java.util.Optional;
import org.camunda.bpm.client.exception.NotFoundException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.requestid.RequestId;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.LOG_TASK_GONE;

/**
 * Reports a failed external task back to the engine, and logs a failure that becomes an incident. The description of
 * the failure becomes the incident message once the retries are exhausted, so it carries the attempt and the request id
 * as well.
 */
@Component
public class FailureHandler {

	private static final Logger LOG = LoggerFactory.getLogger(FailureHandler.class);

	private static final String RETRIED_FAILURE = "%s. Attempt %d of %d, x-request-id %s";
	private static final String NOT_RETRIED_FAILURE = "%s. Attempt %d, not retried, x-request-id %s";

	private final int maxRetries;

	private final long retryTimeoutInMilliseconds;

	FailureHandler(
		@Value("${camunda.worker.max.retries}") final int maxRetries,
		@Value("${camunda.worker.retry.timeout}") final long retryTimeoutInMilliseconds) {
		this.maxRetries = maxRetries;
		this.retryTimeoutInMilliseconds = retryTimeoutInMilliseconds;
	}

	public void reportRetryableFailure(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String description) {
		handleFailure(externalTaskService, externalTask, toFailureMessage(externalTask, description, true), retriesLeftAfterThisFailure(externalTask));
	}

	/** For a failure no retry can fix: the incident is raised on the first attempt. */
	public void raiseIncident(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String description) {
		handleFailure(externalTaskService, externalTask, toFailureMessage(externalTask, description, false), 0);
	}

	/** A task that is gone was taken away by a cancellation or deletion; there is no failure to log. */
	private void handleFailure(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String message, final int retries) {
		try {
			externalTaskService.handleFailure(externalTask.getId(),
				message, // errorMessage - surfaces as the incident message
				null, // errorDetails
				retries,
				retryTimeoutInMilliseconds);
		} catch (final NotFoundException e) {
			LOG.info(LOG_TASK_GONE, sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getProcessInstanceId()));
			return;
		}

		if (retries == 0) {
			LOG.error("Incident in task {} of process instance {}: {}", sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getProcessInstanceId()),
				sanitizeForLogging(message));
		}
	}

	private String toFailureMessage(final ExternalTask externalTask, final String description, final boolean retryable) {
		if (retryable) {
			return RETRIED_FAILURE.formatted(description, attemptOf(externalTask), maxRetries + 1, RequestId.get());
		}
		return NOT_RETRIED_FAILURE.formatted(description, attemptOf(externalTask), RequestId.get());
	}

	/** Whether a failure now would raise the incident, so a step can settle for less instead of failing for good. */
	public boolean isLastAttempt(final ExternalTask externalTask) {
		return retriesLeftAfterThisFailure(externalTask) == 0;
	}

	/**
	 * The engine holds no retries before the first failure and the retries left after it. Clamped, since a max.retries
	 * changed while a task is failing would otherwise count past the end.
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
