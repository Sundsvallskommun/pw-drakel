package se.sundsvall.drakel.service;

import generated.se.sundsvall.operaton.ProcessInstanceDto;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.drakel.api.model.ErrandEvent;
import se.sundsvall.drakel.api.model.StartVariables;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;
import se.sundsvall.drakel.service.model.ProcessType;
import se.sundsvall.drakel.service.model.ReportTarget;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT;
import static org.springframework.util.StringUtils.hasText;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.Constants.MESSAGE_ERRAND_WITHDRAWN;
import static se.sundsvall.drakel.Constants.MESSAGE_PAYMENT_DECISION_RECEIVED;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICATION_MONTH;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_CO_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_FROM_DATE;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_PAYMENT_DECISION;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_TO_DATE;

@Service
public class ProcessService {

	private static final Logger LOG = LoggerFactory.getLogger(ProcessService.class);

	private static final String SUB_TYPE_ERRAND = "ERRAND";
	private static final String SUB_TYPE_DECISION = "DECISION";
	private static final String SUB_TYPE_WITHDRAWN = "WITHDRAWN";
	private static final String SUB_TYPE_SIGNAL = "SIGNAL";

	private final OperatonIntegration operatonIntegration;
	private final ProcessReportService processReportService;

	ProcessService(final OperatonIntegration operatonIntegration, final ProcessReportService processReportService) {
		this.operatonIntegration = operatonIntegration;
		this.processReportService = processReportService;
	}

	public void handleErrandEvent(final String municipalityId, final String namespace, final ErrandEvent errandEvent) {
		if (errandEvent.getEventType() == ErrandEvent.EventType.DELETE) {
			deleteProcessInstances(errandEvent);
			return;
		}
		requireEventFields(errandEvent);

		final var instances = operatonIntegration.findProcessInstances(errandEvent.getErrandId(), errandEvent.getProcessKey());
		if (instances.isEmpty()) {
			startProcessWhenAllowed(municipalityId, namespace, errandEvent);
		} else {
			correlateMessage(municipalityId, namespace, errandEvent, instances);
			if (errandEvent.getEventType() == ErrandEvent.EventType.UPDATE && isCorrectionOrDecision(errandEvent.getEventSubType())) {
				instances.forEach(instance -> retryStuckTasks(errandEvent, instance.getId()));
			}
		}
	}

	private static void requireEventFields(final ErrandEvent errandEvent) {
		final var subType = errandEvent.getEventSubType();
		if (SUB_TYPE_DECISION.equalsIgnoreCase(subType) && errandEvent.getDecision() == null) {
			throw Problem.valueOf(BAD_REQUEST, "A decision event must carry the decision");
		}
		if (SUB_TYPE_SIGNAL.equalsIgnoreCase(subType) && !hasText(errandEvent.getSignalName())) {
			throw Problem.valueOf(BAD_REQUEST, "A signal event must carry the signal name");
		}
	}

	private static boolean isCorrectionOrDecision(final String eventSubType) {
		return SUB_TYPE_ERRAND.equalsIgnoreCase(eventSubType) || SUB_TYPE_DECISION.equalsIgnoreCase(eventSubType);
	}

	// A case worker who corrected the errand or decided it gets the step that stood on an incident tried once more. The
	// message is already correlated, so a failure here must cost the retry rather than the event.
	private void retryStuckTasks(final ErrandEvent errandEvent, final String processInstanceId) {
		try {
			operatonIntegration.retryStuckExternalTasks(processInstanceId)
				.forEach(task -> LOG.info("Gave task {} at activity {} of process instance {} of errand {} a new attempt", sanitizeForLogging(task.getId()),
					sanitizeForLogging(task.getActivityId()), sanitizeForLogging(processInstanceId), sanitizeForLogging(errandEvent.getErrandId())));
		} catch (final Exception e) {
			LOG.error("Could not give the stuck tasks of process instance {} of errand {} a new attempt", sanitizeForLogging(processInstanceId),
				sanitizeForLogging(errandEvent.getErrandId()), e);
		}
	}

	private void deleteProcessInstances(final ErrandEvent errandEvent) {
		operatonIntegration.findProcessInstances(errandEvent.getErrandId(), null)
			.forEach(processInstance -> {
				LOG.info("Deleting process instance {} of deleted errand {}", sanitizeForLogging(processInstance.getId()), sanitizeForLogging(errandEvent.getErrandId()));
				operatonIntegration.deleteProcessInstance(processInstance.getId());
			});
	}

	private void startProcessWhenAllowed(final String municipalityId, final String namespace, final ErrandEvent errandEvent) {
		if (!hasText(errandEvent.getProcessKey())) {
			LOG.info("Errand {} carries no process key, so there is no process to start", sanitizeForLogging(errandEvent.getErrandId()));
			return;
		}

		if (!errandEvent.isStartAllowed()) {
			LOG.info("Event {} on errand {} is not allowed to start a process", sanitizeForLogging(errandEvent.getEventId()), sanitizeForLogging(errandEvent.getErrandId()));
			return;
		}

		final var processType = ProcessType.fromKey(errandEvent.getProcessKey())
			.orElseThrow(() -> Problem.valueOf(UNPROCESSABLE_CONTENT, "Process key '%s' matches no deployed process definition".formatted(errandEvent.getProcessKey())));
		final var startVariables = toStartVariables(errandEvent.getStartVariables());
		requireStartVariables(processType, startVariables);

		final var instance = operatonIntegration.startProcess(municipalityId, namespace, errandEvent.getErrandId(), processType.getKey(), startVariables);

		LOG.info("Started process {} as instance {} for errand {}", sanitizeForLogging(processType.getKey()), sanitizeForLogging(instance.getId()),
			sanitizeForLogging(errandEvent.getErrandId()));

		processReportService.reportStarted(
			new ReportTarget(municipalityId, namespace, errandEvent.getErrandId(), instance.getId(), processType.getKey(), null), instance.getDefinitionId());
	}

	/** The variables the model reads at start, by their process variable names. A variable the event lacks is null. */
	private static Map<String, String> toStartVariables(final StartVariables startVariables) {
		final var source = Optional.ofNullable(startVariables).orElseGet(StartVariables::create);
		final var variables = new HashMap<String, String>();
		variables.put(PROCESS_VARIABLE_APPLICANT, source.getApplicant());
		variables.put(PROCESS_VARIABLE_CO_APPLICANT, source.getCoApplicant());
		variables.put(PROCESS_VARIABLE_APPLICATION_MONTH, source.getApplicationMonth());
		variables.put(PROCESS_VARIABLE_FROM_DATE, Optional.ofNullable(source.getFromDate()).map(Object::toString).orElse(null));
		variables.put(PROCESS_VARIABLE_TO_DATE, Optional.ofNullable(source.getToDate()).map(Object::toString).orElse(null));
		return variables;
	}

	/**
	 * A variable the model needs and lacks would fail the process at its second step, after the errand's status was already
	 * set, so a start without them is refused.
	 */
	private static void requireStartVariables(final ProcessType processType, final Map<String, String> startVariables) {
		final var required = new ArrayList<>(List.of(PROCESS_VARIABLE_APPLICANT, PROCESS_VARIABLE_APPLICATION_MONTH));
		if (processType.needsSsbtekWindow()) {
			required.addAll(List.of(PROCESS_VARIABLE_FROM_DATE, PROCESS_VARIABLE_TO_DATE));
		}
		final var missing = required.stream().filter(name -> !hasText(startVariables.get(name))).toList();
		if (!missing.isEmpty()) {
			throw Problem.valueOf(BAD_REQUEST, "Process '%s' needs start variables %s".formatted(processType.getKey(), missing));
		}
	}

	private void correlateMessage(final String municipalityId, final String namespace, final ErrandEvent errandEvent, final List<ProcessInstanceDto> instances) {
		final var messageName = toMessageName(errandEvent);
		if (messageName.isEmpty()) {
			return;
		}

		final var name = messageName.get();
		operatonIntegration.correlateMessage(name, errandEvent.getErrandId(), toMessageVariables(errandEvent))
			.ifPresentOrElse(
				instanceId -> {
					LOG.info("Correlated '{}' for errand {} to process instance {}", sanitizeForLogging(name), sanitizeForLogging(errandEvent.getErrandId()),
						sanitizeForLogging(instanceId));
					reportCorrelatedInstance(municipalityId, namespace, errandEvent, instances, instanceId);
				},
				() -> LOG.info("Message '{}' reached no running process of errand {}", sanitizeForLogging(name), sanitizeForLogging(errandEvent.getErrandId())));
	}

	// Taken from the instances found before the correlation, since an instance the message ended is gone from the engine.
	private void reportCorrelatedInstance(final String municipalityId, final String namespace, final ErrandEvent errandEvent, final List<ProcessInstanceDto> instances,
		final String instanceId) {
		instances.stream()
			.filter(instance -> instanceId.equals(instance.getId()))
			.findFirst()
			.ifPresent(instance -> processReportService.reportCompletedOrWaitState(
				new ReportTarget(municipalityId, namespace, errandEvent.getErrandId(), instanceId, instance.getDefinitionKey(), null), instance.getDefinitionId()));
	}

	private static Optional<String> toMessageName(final ErrandEvent errandEvent) {
		final var subType = errandEvent.getEventSubType();
		if (SUB_TYPE_DECISION.equalsIgnoreCase(subType)) {
			return Optional.of(MESSAGE_PAYMENT_DECISION_RECEIVED);
		}
		if (SUB_TYPE_WITHDRAWN.equalsIgnoreCase(subType)) {
			// The withdrawal reaches every instance of the errand, not only the first.
			return Optional.of(MESSAGE_ERRAND_WITHDRAWN);
		}
		if (SUB_TYPE_SIGNAL.equalsIgnoreCase(subType)) {
			return Optional.of(errandEvent.getSignalName());
		}
		// Nothing in the models waits for any other change of the errand.
		return Optional.empty();
	}

	private static Map<String, String> toMessageVariables(final ErrandEvent errandEvent) {
		if (SUB_TYPE_DECISION.equalsIgnoreCase(errandEvent.getEventSubType())) {
			return Map.of(PROCESS_VARIABLE_PAYMENT_DECISION, errandEvent.getDecision().name());
		}
		return Map.of();
	}
}
