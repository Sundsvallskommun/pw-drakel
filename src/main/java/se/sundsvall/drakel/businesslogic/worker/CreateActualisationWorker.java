package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.service.FinancialAssistanceService;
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

	private final FinancialAssistanceService financialAssistanceService;

	CreateActualisationWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final FinancialAssistanceService financialAssistanceService) {
		super(processReportService, failureHandler);
		this.financialAssistanceService = financialAssistanceService;
	}

	@Override
	protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask) {
		// The errand is required: care-management finds an actualisation already created for it only through its id.
		final var errandId = getRequiredVariable(externalTask, PROCESS_VARIABLE_ERRAND_ID);
		final var actualisationId = financialAssistanceService.createActualisation(
			getRequiredVariable(externalTask, PROCESS_VARIABLE_MUNICIPALITY_ID),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_NAMESPACE),
			errandId,
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICANT),
			getRequiredVariable(externalTask, PROCESS_VARIABLE_APPLICATION_MONTH));

		actualisationId.ifPresentOrElse(
			id -> logInfo("Actualisation {} created for errand {}", id, sanitizeForLogging(errandId)),
			() -> logInfo("Care management answered no actualisation id for errand {}", sanitizeForLogging(errandId)));

		return actualisationId
			.<Map<String, Object>>map(id -> Map.of(PROCESS_VARIABLE_ACTUALISATION_ID, id))
			.orElseGet(Map::of);
	}
}
