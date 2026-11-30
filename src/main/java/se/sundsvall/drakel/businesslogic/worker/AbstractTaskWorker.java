package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import org.camunda.bpm.client.exception.NotFoundException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskHandler;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.exception.StepSkippedException;

public abstract class AbstractTaskWorker implements ExternalTaskHandler {

	static final String PROCESS_VARIABLE_REQUEST_ID = "requestId";

	private final Logger logger = LoggerFactory.getLogger(getClass());

	private final FailureHandler failureHandler;

	protected AbstractTaskWorker(final FailureHandler failureHandler) {
		this.failureHandler = failureHandler;
	}

	protected abstract Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService);

	@Override
	public void execute(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		RequestId.init(externalTask.getVariable(PROCESS_VARIABLE_REQUEST_ID));
		try {
			runAndTellEngine(externalTask, externalTaskService);
		} catch (final NotFoundException e) {
			logger.info("Task {} of process instance {} is gone, it was cancelled or taken by another worker", externalTask.getId(), externalTask.getProcessInstanceId());
		} finally {
			RequestId.reset();
		}
	}

	private void runAndTellEngine(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		try {
			externalTaskService.complete(externalTask, executeBusinessLogic(externalTask, externalTaskService));
		} catch (final NotFoundException e) {
			throw e;
		} catch (final StepSkippedException e) {
			failureHandler.handleSkipped(externalTaskService, externalTask, e.getMessage());
		} catch (final NonRetryableException e) {
			failureHandler.handleIncident(externalTaskService, externalTask, e.getMessage());
		} catch (final Exception e) {
			failureHandler.handleException(externalTaskService, externalTask, e.getMessage());
		}
	}
}
