package se.sundsvall.drakel.businesslogic.worker;

import java.util.HashMap;
import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.service.ActualisationService;
import se.sundsvall.drakel.service.ProcessReportService;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ACTUALISATION_CREATED;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ACTUALISATION_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICATION_MONTH;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_CASEWORKER_USER_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_LIFECARE_SERVICE_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@Component
@ExternalTaskSubscription(topicName = "CreateActualisationTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class CreateActualisationWorker extends AbstractTaskWorker {

	private final ActualisationService actualisationService;

	CreateActualisationWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final ActualisationService actualisationService) {
		super(processReportService, failureHandler);
		this.actualisationService = actualisationService;
	}

	/** The id goes into the process, so the record step can write it to care-management however often it is retried. */
	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask) {
		// The errand is required: an actualisation already recorded on it is found only through its id.
		final var errandId = getRequiredVariable(externalTask, PROCESS_VARIABLE_ERRAND_ID);
		final var actualisation = actualisationService.createActualisation(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICANT),
			getRequiredMonthVariable(externalTask, PROCESS_VARIABLE_APPLICATION_MONTH));

		logInfo("Actualisation {} {} for errand {}", actualisation.actualisationId(), toLogVerb(actualisation.created()), sanitizeForLogging(errandId));

		// A HashMap, since service and caseworker may be null.
		final var variables = new HashMap<String, Object>();
		variables.put(PROCESS_VARIABLE_ACTUALISATION_ID, actualisation.actualisationId());
		variables.put(PROCESS_VARIABLE_ACTUALISATION_CREATED, actualisation.created());
		variables.put(PROCESS_VARIABLE_LIFECARE_SERVICE_ID, actualisation.serviceId());
		variables.put(PROCESS_VARIABLE_CASEWORKER_USER_ID, actualisation.assignedUserId());
		return variables;
	}

	private static String toLogVerb(final boolean created) {
		if (created) {
			return "created";
		}
		return "already recorded";
	}
}
