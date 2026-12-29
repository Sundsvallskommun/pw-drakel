package se.sundsvall.drakel.businesslogic.worker;

import java.util.List;
import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.service.ActualisationService;
import se.sundsvall.drakel.service.ProcessReportService;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ACTUALISATION_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_CASEWORKER_USER_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_LIFECARE_SERVICE_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@Component
@ExternalTaskSubscription(topicName = "RecordActualisationTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class RecordActualisationWorker extends AbstractTaskWorker {

	private final ActualisationService actualisationService;

	RecordActualisationWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final ActualisationService actualisationService) {
		super(processReportService, failureHandler);
		this.actualisationService = actualisationService;
	}

	/** The step completes with no variables; {@link #executeStep} adds its activity. */
	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask) {
		return executeStep(externalTask).variables();
	}

	/** The archive's outcome goes into the step's report, so the caseworker sees an application missing from Lifecare. */
	@Override
	protected StepResult executeStep(final ExternalTask externalTask) {
		final var errandId = getRequiredVariable(externalTask, PROCESS_VARIABLE_ERRAND_ID);
		final var actualisationId = getRequiredIntegerVariable(externalTask, PROCESS_VARIABLE_ACTUALISATION_ID);
		final var archiveActivity = actualisationService.recordActualisation(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICANT),
			actualisationId,
			getOptionalIntegerVariable(externalTask, PROCESS_VARIABLE_LIFECARE_SERVICE_ID),
			getOptionalVariable(externalTask, PROCESS_VARIABLE_CASEWORKER_USER_ID));

		logInfo("Actualisation {} recorded for errand {}", actualisationId, sanitizeForLogging(errandId));

		return new StepResult(Map.of(), List.of(archiveActivity.activityId(externalTask.getActivityId())));
	}
}
