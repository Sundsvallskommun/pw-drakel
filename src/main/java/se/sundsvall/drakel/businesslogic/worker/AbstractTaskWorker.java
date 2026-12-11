package se.sundsvall.drakel.businesslogic.worker;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.camunda.bpm.client.exception.BadRequestException;
import org.camunda.bpm.client.exception.EngineException;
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
import se.sundsvall.drakel.service.ProcessReportService;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.LOG_TASK_GONE;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_REQUEST_ID;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

public abstract class AbstractTaskWorker implements ExternalTaskHandler {

	// Long enough for every call and report in a run to time out, so the lock cannot expire mid-run and let another
	// worker repeat the run. The worst case is the actualisation's create step: four Lifecare calls of up to 95 seconds
	// each, about six minutes, then its care-management calls and the reports before and after the step.
	protected static final long LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS = 20 * 60 * 1000L;

	private final Logger logger;

	protected final ProcessReportService processReportService;
	protected final FailureHandler failureHandler;

	protected AbstractTaskWorker(final ProcessReportService processReportService, final FailureHandler failureHandler) {
		this.logger = LoggerFactory.getLogger(getClass());
		this.processReportService = processReportService;
		this.failureHandler = failureHandler;
	}

	/** A step that failed says so by throwing: the returned variables always complete the task. */
	protected abstract Map<String, Object> executeBusinessLogic(final ExternalTask externalTask);

	/** A step that has activities to report overrides this instead of using {@link #executeBusinessLogic}. */
	protected StepResult executeStep(final ExternalTask externalTask) {
		return new StepResult(executeBusinessLogic(externalTask), List.of());
	}

	@Override
	public void execute(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		RequestId.init(externalTask.getVariable(PROCESS_VARIABLE_REQUEST_ID));
		try {
			processReportService.reportRunning(externalTask);
			completeTask(externalTask, externalTaskService, executeStep(externalTask));
		} catch (final NonRetryableException e) {
			logException(externalTask, e);
			failureHandler.raiseIncident(externalTaskService, externalTask, toIncidentText(e));
		} catch (final Exception e) {
			logRetryableException(externalTask, e);
			failureHandler.reportRetryableFailure(externalTaskService, externalTask, toIncidentText(e));
		} finally {
			RequestId.reset();
		}
	}

	private void completeTask(final ExternalTask externalTask, final ExternalTaskService externalTaskService, final StepResult result) {
		try {
			externalTaskService.complete(externalTask, result.variables());
		} catch (final NotFoundException e) {
			logInfo(LOG_TASK_GONE, sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getProcessInstanceId()));
			processReportService.reportTaskGone(externalTask);
			return;
		} catch (final BadRequestException | EngineException e) {
			logException(externalTask, e);
			failureHandler.raiseIncident(externalTaskService, externalTask, toIncidentText(e));
			return;
		} catch (final Exception e) {
			// The step has run, but the engine may not have heard of it, so a reported failure could run it again at once. The
			// engine hands the task out again once its lock runs out.
			logException(externalTask, e);
			return;
		}
		processReportService.reportStepCompleted(externalTask, result.activities());
	}

	protected void logInfo(final String message, final Object... arguments) {
		logger.info(message, arguments);
	}

	/** Without the exception itself: a client's message holds the URL it called, which can carry a personal number. */
	protected void logException(final ExternalTask externalTask, final Exception exception) {
		logger.error("{} in {} for task with id {} and business key {}: {}", exception.getClass().getName(), this.getClass().getSimpleName(),
			sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getBusinessKey()), sanitizeForLogging(toIncidentText(exception)));
	}

	/** A failure that may pass on a retry is a warning; the failure handler logs the incident if it does not. */
	private void logRetryableException(final ExternalTask externalTask, final Exception exception) {
		logger.warn("{} in {} for task with id {} and business key {}: {}", exception.getClass().getName(), this.getClass().getSimpleName(),
			sanitizeForLogging(externalTask.getId()), sanitizeForLogging(externalTask.getBusinessKey()), sanitizeForLogging(toIncidentText(exception)));
	}

	/** A variable the model does not map, maps blank or maps to something else than a string, is wrong on every retry. */
	protected String getRequiredVariable(final ExternalTask externalTask, final String name) {
		final var value = getOptionalVariable(externalTask, name);
		if (value == null) {
			throw new NonRetryableException("Process variable '%s' is missing".formatted(name));
		}
		if (!StringUtils.hasText(value)) {
			throw new NonRetryableException("Process variable '%s' is missing or blank".formatted(name));
		}
		return value;
	}

	/** A required variable that must be a month, {@code yyyy-MM}. Another form is wrong on every retry. */
	protected YearMonth getRequiredMonthVariable(final ExternalTask externalTask, final String name) {
		final var value = getRequiredVariable(externalTask, name);
		try {
			return YearMonth.parse(value);
		} catch (final DateTimeParseException e) {
			throw new NonRetryableException("Process variable '%s' is not a month (yyyy-MM)".formatted(name), e);
		}
	}

	/** A required variable that must be a date, {@code yyyy-MM-dd}. Another form is wrong on every retry. */
	protected LocalDate getRequiredDateVariable(final ExternalTask externalTask, final String name) {
		final var value = getRequiredVariable(externalTask, name);
		try {
			return LocalDate.parse(value);
		} catch (final DateTimeParseException e) {
			throw new NonRetryableException("Process variable '%s' is not a date (yyyy-MM-dd)".formatted(name), e);
		}
	}

	/** Null when the model does not map the variable. A value of another type than a string is wrong on every retry. */
	protected String getOptionalVariable(final ExternalTask externalTask, final String name) {
		final Object value = externalTask.getVariable(name);
		if (value != null && !(value instanceof String)) {
			throw new NonRetryableException("Process variable '%s' is not a string".formatted(name));
		}
		return (String) value;
	}

	/** A variable that is missing or not an integer is wrong on every retry. */
	protected Integer getRequiredIntegerVariable(final ExternalTask externalTask, final String name) {
		return Optional.ofNullable(getOptionalIntegerVariable(externalTask, name))
			.orElseThrow(() -> new NonRetryableException("Process variable '%s' is missing".formatted(name)));
	}

	/** Null when the process has no such variable. A value of another type than an integer is wrong on every retry. */
	protected Integer getOptionalIntegerVariable(final ExternalTask externalTask, final String name) {
		final Object value = externalTask.getVariable(name);
		if (value != null && !(value instanceof Integer)) {
			throw new NonRetryableException("Process variable '%s' is not an integer".formatted(name));
		}
		return (Integer) value;
	}

	/** The errand of a step that maps no errandId, or a blank one, is the process's business key. */
	protected String getErrandIdOrBusinessKey(final ExternalTask externalTask) {
		final Object errandId = externalTask.getVariable(PROCESS_VARIABLE_ERRAND_ID);
		if (errandId != null && !(errandId instanceof String)) {
			throw new NonRetryableException("Process variable '%s' is not a string".formatted(PROCESS_VARIABLE_ERRAND_ID));
		}
		return Optional.ofNullable((String) errandId)
			.filter(StringUtils::hasText)
			.or(() -> Optional.ofNullable(externalTask.getBusinessKey()).filter(StringUtils::hasText))
			.orElseThrow(() -> new NonRetryableException("Process variable '%s' is missing or blank and the process has no business key".formatted(PROCESS_VARIABLE_ERRAND_ID)));
	}
}
