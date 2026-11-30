package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskHandler;
import org.camunda.bpm.client.task.ExternalTaskService;
import se.sundsvall.dept44.requestid.RequestId;

public abstract class AbstractTaskWorker implements ExternalTaskHandler {

	static final String PROCESS_VARIABLE_REQUEST_ID = "requestId";

	protected abstract Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService);

	@Override
	public void execute(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		RequestId.init(externalTask.getVariable(PROCESS_VARIABLE_REQUEST_ID));
		try {
			externalTaskService.complete(externalTask, executeBusinessLogic(externalTask, externalTaskService));
		} finally {
			RequestId.reset();
		}
	}
}
