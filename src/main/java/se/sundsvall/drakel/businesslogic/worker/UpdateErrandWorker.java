package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.service.ErrandService;
import se.sundsvall.drakel.service.ProcessReportService;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@Component
@ExternalTaskSubscription(topicName = "UpdateErrandTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class UpdateErrandWorker extends AbstractTaskWorker {

	private final ErrandService errandService;

	UpdateErrandWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final ErrandService errandService) {
		super(processReportService, failureHandler);
		this.errandService = errandService;
	}

	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask) {
		// The errand is required: the step writes to it, so it must be the errand the model maps, not a fallback.
		final var errandId = getRequiredVariable(externalTask, PROCESS_VARIABLE_ERRAND_ID);
		errandService.updateErrand(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			externalTask.getAllVariables());

		logInfo("Errand {} updated", sanitizeForLogging(errandId));

		return Map.of();
	}
}
