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
 * Reports a failed or skipped external task back to the engine, and logs a failure that becomes an incident. The
 * description of the failure becomes the incident message once the retries are exhausted, so it carries the attempt and
 * the request id as well.
 */
@Component
public class FailureHandler {

	// Must match the errorCode of the bpmn:error that the boundary event of a skippable step catches.
	static final String BPMN_ERROR_STEP_SKIPPED = "step_skipped";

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

	/**
	 * For a step with nothing to do for this errand: the error is thrown into the model, where a boundary event takes the
	 * process past the step. Returns true when it was thrown.
	 */
	public boolean skipStep(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String description) {
		final var message = "%s, x-request-id %s".formatted(description, RequestId.get());
		return tellEngineUnlessTaskGone(externalTask, () -> externalTaskService.handleBpmnError(externalTask, BPMN_ERROR_STEP_SKIPPED, message));
	}

	private void handleFailure(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String message, final int retries) {
		if (!tellEngineUnlessTaskGone(externalTask, () -> externalTaskService.handleFailure(externalTask.getId(),
			message, // errorMessage - surfaces as the incident message
			null, // errorDetails
			retries,
			retryTimeoutInMilliseconds))) {
			return;
		}

		if (retries == 0) {
			LOG.error("Incident in task {} of process instance {}: {}", sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getProcessInstanceId()),
				sanitizeForLogging(message));
		}
	}

	/** A task that is gone was taken away by a cancellation or deletion; there is no failure to log. */
	private static boolean tellEngineUnlessTaskGone(final ExternalTask externalTask, final Runnable engineCall) {
		try {
			engineCall.run();
			return true;
		} catch (final NotFoundException e) {
			LOG.info(LOG_TASK_GONE, sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getProcessInstanceId()));
			return false;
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
