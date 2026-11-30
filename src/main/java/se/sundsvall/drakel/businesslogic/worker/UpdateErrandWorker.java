package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import java.util.Optional;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.service.ErrandService;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@Component
@ExternalTaskSubscription(topicName = "UpdateErrandTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class UpdateErrandWorker extends AbstractTaskWorker {

	private final ErrandService errandService;

	UpdateErrandWorker(final FailureHandler failureHandler, final ErrandService errandService) {
		super(failureHandler);
		this.errandService = errandService;
	}

	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		final var errandId = required(getErrandId(externalTask), PROCESS_VARIABLE_ERRAND_ID);
		errandService.updateErrand(
			required(getMunicipalityId(externalTask), PROCESS_VARIABLE_MUNICIPALITY_ID),
			required(getNamespace(externalTask), PROCESS_VARIABLE_NAMESPACE),
			errandId,
			externalTask.getAllVariables());

		logInfo("Errand {} updated", sanitizeForLogging(errandId));

		return Map.of();
	}

	// A variable the model does not map is missing on every retry.
	private static String required(final String value, final String name) {
		return Optional.ofNullable(value)
			.orElseThrow(() -> new NonRetryableException("Process variable '%s' is missing".formatted(name)));
	}
}
