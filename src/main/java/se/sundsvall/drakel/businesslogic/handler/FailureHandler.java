package se.sundsvall.drakel.businesslogic.handler;

import java.util.Optional;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.requestid.RequestId;

@Component
public class FailureHandler {

	static final String BPMN_ERROR_STEP_SKIPPED = "step_skipped";

	private static final Logger LOG = LoggerFactory.getLogger(FailureHandler.class);

	private static final String RETRIED_FAILURE = "%s. Attempt %d of %d, x-request-id %s";
	private static final String UNRETRIED_FAILURE = "%s. Attempt %d, not retried, x-request-id %s";

	private final int maxRetries;

	private final long retryTimeout;

	public FailureHandler(@Value("${camunda.worker.max.retries}") final int maxRetries, @Value("${camunda.worker.retry.timeout}") final long retryTimeout) {
		this.maxRetries = maxRetries;
		this.retryTimeout = retryTimeout;
	}

	public void handleException(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String description) {
		final var message = RETRIED_FAILURE.formatted(description, attemptOf(externalTask), maxRetries, RequestId.get());
		failTask(externalTaskService, externalTask, message, calculateRetries(externalTask));
	}

	public void handleIncident(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String description) {
		final var message = UNRETRIED_FAILURE.formatted(description, attemptOf(externalTask), RequestId.get());
		failTask(externalTaskService, externalTask, message, 0);
	}

	public void handleSkipped(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String description) {
		externalTaskService.handleBpmnError(externalTask, BPMN_ERROR_STEP_SKIPPED, description);
	}

	private void failTask(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String message, final int retries) {
		externalTaskService.handleFailure(externalTask.getId(), message, null, retries, retryTimeout);
		if (retries == 0) {
			LOG.error("Incident in task {} of process instance {}, retries {}: {}", externalTask.getId(), externalTask.getProcessInstanceId(), retries, message);
		}
	}

	private int attemptOf(final ExternalTask externalTask) {
		return Optional.ofNullable(externalTask.getRetries())
			.map(retries -> maxRetries - retries + 1)
			.orElse(1);
	}

	private int calculateRetries(final ExternalTask externalTask) {
		return Optional.ofNullable(externalTask.getRetries())
			.orElse(maxRetries) - 1;
	}
}
