package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import java.util.Optional;
import org.camunda.bpm.client.exception.NotFoundException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskHandler;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.exception.StepSkippedException;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.LOG_TASK_GONE;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_REQUEST_ID;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

public abstract class AbstractTaskWorker implements ExternalTaskHandler {

	// Guards against double writes by a step that creates or changes something outside the process. It covers every call of
	// a run timing out, since a lock that expires mid-run lets another pod write a second time. Steps that only read keep
	// the client's default.
	protected static final long LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS = 15 * 60 * 1000L;

	private final Logger logger;

	protected final FailureHandler failureHandler;

	protected AbstractTaskWorker(final FailureHandler failureHandler) {
		this.logger = LoggerFactory.getLogger(getClass());
		this.failureHandler = failureHandler;
	}

	/** A step that failed says so by throwing: the returned variables always complete the task. */
	protected abstract Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService);

	@Override
	public void execute(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		RequestId.init(externalTask.getVariable(PROCESS_VARIABLE_REQUEST_ID));
		try {
			externalTaskService.complete(externalTask, executeBusinessLogic(externalTask, externalTaskService));
		} catch (final NotFoundException e) {
			// The task is gone: the process was cancelled or deleted while the step ran, or another worker completed it after
			// the lock ran out. There is nothing to retry.
			logInfo(LOG_TASK_GONE, sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getProcessInstanceId()));
		} catch (final StepSkippedException e) {
			logInfo("Task {} skipped: {}", sanitizeForLogging(externalTask.getId()), sanitizeForLogging(e.getMessage()));
			failureHandler.skipStep(externalTaskService, externalTask, e.getMessage());
		} catch (final NonRetryableException e) {
			logException(externalTask, e);
			handleFailure(externalTaskService, externalTask, toIncidentText(e), false);
		} catch (final Exception e) {
			logException(externalTask, e);
			handleFailure(externalTaskService, externalTask, toIncidentText(e), true);
		} finally {
			RequestId.reset();
		}
	}

	protected void handleFailure(final ExternalTaskService externalTaskService, final ExternalTask externalTask, final String message, final boolean retryable) {
		if (retryable) {
			failureHandler.reportRetryableFailure(externalTaskService, externalTask, message);
		} else {
			failureHandler.raiseIncident(externalTaskService, externalTask, message);
		}
	}

	protected void logInfo(final String message, final Object... arguments) {
		logger.info(message, arguments);
	}

	protected void logException(final ExternalTask externalTask, final Exception exception) {
		logger.error("Exception occurred in {} for task with id {} and business key {}", this.getClass().getSimpleName(), sanitizeForLogging(externalTask.getId()),
			sanitizeForLogging(externalTask.getBusinessKey()), exception);
	}

	protected String getMunicipalityId(final ExternalTask externalTask) {
		return externalTask.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID);
	}

	protected String getNamespace(final ExternalTask externalTask) {
		return externalTask.getVariable(PROCESS_VARIABLE_NAMESPACE);
	}

	protected String getErrandId(final ExternalTask externalTask) {
		return externalTask.getVariable(PROCESS_VARIABLE_ERRAND_ID);
	}

	/** A variable the model does not map, or maps to something else than a string, is wrong on every retry. */
	protected String getRequiredVariable(final ExternalTask externalTask, final String name) {
		final Object value = externalTask.getVariable(name);
		if (value == null) {
			throw new NonRetryableException("Process variable '%s' is missing".formatted(name));
		}
		if (!(value instanceof final String text)) {
			throw new NonRetryableException("Process variable '%s' is not a string".formatted(name));
		}
		return text;
	}

	/** The errand of a step that maps no errandId is the process's business key. */
	protected String getErrandIdOrBusinessKey(final ExternalTask externalTask) {
		return Optional.ofNullable(getErrandId(externalTask))
			.or(() -> Optional.ofNullable(externalTask.getBusinessKey()))
			.filter(StringUtils::hasText)
			.orElseThrow(() -> new NonRetryableException("Process variable '%s' is missing and the process has no business key".formatted(PROCESS_VARIABLE_ERRAND_ID)));
	}
}
