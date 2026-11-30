package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.service.ErrandService;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

/**
 * The notification's description and content are process variables, kept in the engine's history, so a model must put
 * no personal data or case content in them.
 */
@Component
@ExternalTaskSubscription(topicName = "CreateErrandNotificationTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class CreateErrandNotificationWorker extends AbstractTaskWorker {

	static final String PROCESS_VARIABLE_NOTIFICATION_DESCRIPTION = "notificationDescription";
	static final String PROCESS_VARIABLE_NOTIFICATION_CONTENT = "notificationContent";
	static final String PROCESS_VARIABLE_NOTIFICATION_SUB_TYPE = "notificationSubType";

	private final ErrandService errandService;

	CreateErrandNotificationWorker(final FailureHandler failureHandler, final ErrandService errandService) {
		super(failureHandler);
		this.errandService = errandService;
	}

	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		final var errandId = getErrandIdOrBusinessKey(externalTask);
		errandService.notifyAssignedCaseworker(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NOTIFICATION_DESCRIPTION),
			externalTask.getVariable(PROCESS_VARIABLE_NOTIFICATION_CONTENT),
			externalTask.getVariable(PROCESS_VARIABLE_NOTIFICATION_SUB_TYPE));

		logInfo("Caseworker of errand {} notified", sanitizeForLogging(errandId));

		return Map.of();
	}
}
