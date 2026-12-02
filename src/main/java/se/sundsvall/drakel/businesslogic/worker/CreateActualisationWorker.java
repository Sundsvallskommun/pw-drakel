package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.service.ActualisationService;
import se.sundsvall.drakel.service.ProcessReportService;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICATION_MONTH;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@Component
@ExternalTaskSubscription(topicName = "CreateActualisationTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class CreateActualisationWorker extends AbstractTaskWorker {

	static final String PROCESS_VARIABLE_ACTUALISATION_ID = "actualisationId";

	private final ActualisationService actualisationService;

	CreateActualisationWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final ActualisationService actualisationService) {
		super(processReportService, failureHandler);
		this.actualisationService = actualisationService;
	}

	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask) {
		// The errand is required: an actualisation already created for it is found only through its id.
		final var errandId = getRequiredVariable(externalTask, PROCESS_VARIABLE_ERRAND_ID);
		final var actualisationId = actualisationService.createActualisation(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICANT),
			getRequiredMonthVariable(externalTask, PROCESS_VARIABLE_APPLICATION_MONTH));

		logInfo("Actualisation {} recorded for errand {}", actualisationId, sanitizeForLogging(errandId));

		return Map.of(PROCESS_VARIABLE_ACTUALISATION_ID, actualisationId);
	}
}
