package se.sundsvall.drakel.service;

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

	ProcessService(final OperatonIntegration operatonIntegration) {
		this.operatonIntegration = operatonIntegration;
	}

	public void handleErrandEvent(final String municipalityId, final String namespace, final ErrandEvent errandEvent) {
		if (errandEvent.getEventType() == ErrandEvent.EventType.DELETE) {
			deleteProcess(errandEvent);
			return;
		}

		final var instances = operatonIntegration.findProcessInstances(errandEvent.getErrandId(), errandEvent.getProcessKey());
		if (instances.isEmpty()) {
			startProcess(municipalityId, namespace, errandEvent);
		} else {
			correlateMessage(errandEvent);
			if (errandEvent.getEventType() == ErrandEvent.EventType.UPDATE && givesStuckTasksANewAttempt(errandEvent.getEventSubType())) {
				instances.forEach(instance -> retryStuckTasks(errandEvent, instance.getId()));
			}
		}
	}

	private static boolean givesStuckTasksANewAttempt(final String eventSubType) {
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

	private void deleteProcess(final ErrandEvent errandEvent) {
		operatonIntegration.findProcessInstances(errandEvent.getErrandId(), null)
			.forEach(processInstance -> {
				LOG.info("Deleting process instance {} of deleted errand {}", sanitizeForLogging(processInstance.getId()), sanitizeForLogging(errandEvent.getErrandId()));
				operatonIntegration.deleteProcessInstance(processInstance.getId());
			});
	}

	private void startProcess(final String municipalityId, final String namespace, final ErrandEvent errandEvent) {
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
		if (processType.isReadingSsbtekWindow()) {
			required.addAll(List.of(PROCESS_VARIABLE_FROM_DATE, PROCESS_VARIABLE_TO_DATE));
		}
		final var missing = required.stream().filter(name -> !hasText(startVariables.get(name))).toList();
		if (!missing.isEmpty()) {
			throw Problem.valueOf(BAD_REQUEST, "Process '%s' needs start variables %s".formatted(processType.getKey(), missing));
		}
	}

	private void correlateMessage(final ErrandEvent errandEvent) {
		final var subType = Optional.ofNullable(errandEvent.getEventSubType()).orElse("");
		final String messageName;
		final Map<String, String> processVariables;
		if (SUB_TYPE_DECISION.equalsIgnoreCase(subType)) {
			final var decision = Optional.ofNullable(errandEvent.getDecision())
				.orElseThrow(() -> Problem.valueOf(BAD_REQUEST, "A decision event must carry the decision"));
			messageName = MESSAGE_PAYMENT_DECISION_RECEIVED;
			processVariables = Map.of(PROCESS_VARIABLE_PAYMENT_DECISION, decision.name());
		} else if (SUB_TYPE_WITHDRAWN.equalsIgnoreCase(subType)) {
			messageName = MESSAGE_ERRAND_WITHDRAWN;
			processVariables = Map.of();
		} else if (SUB_TYPE_SIGNAL.equalsIgnoreCase(subType)) {
			messageName = errandEvent.getSignalName();
			processVariables = Map.of();
		} else {
			// Nothing in the models waits for any other change of the errand.
			return;
		}

		if (!hasText(messageName)) {
			LOG.error("Event {} on errand {} is a signal without a name, so there is no message to correlate", sanitizeForLogging(errandEvent.getEventId()),
				sanitizeForLogging(errandEvent.getErrandId()));
			return;
		}

		operatonIntegration.correlateMessage(messageName, errandEvent.getErrandId(), processVariables)
			.ifPresentOrElse(
				instanceId -> LOG.info("Correlated '{}' for errand {} to process instance {}", sanitizeForLogging(messageName), sanitizeForLogging(errandEvent.getErrandId()),
					sanitizeForLogging(instanceId)),
				() -> LOG.info("Message '{}' reached no running process of errand {}", sanitizeForLogging(messageName), sanitizeForLogging(errandEvent.getErrandId())));
	}
}
