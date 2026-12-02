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

	private static final String EVENT_TYPE_UPDATE = "UPDATE";
	private static final String EVENT_TYPE_DELETE = "DELETE";
	private static final String SUB_TYPE_ERRAND = "ERRAND";
	private static final String SUB_TYPE_DECISION = "DECISION";
	private static final String SUB_TYPE_WITHDRAWN = "WITHDRAWN";
	private static final String SUB_TYPE_PROCESS = "PROCESS";

	private final OperatonIntegration operatonIntegration;
	private final ProcessReportService processReportService;

	ProcessService(final OperatonIntegration operatonIntegration, final ProcessReportService processReportService) {
		this.operatonIntegration = operatonIntegration;
		this.processReportService = processReportService;
	}

	public void handleErrandEvent(final String municipalityId, final String namespace, final ErrandEvent errandEvent) {
		if (EVENT_TYPE_DELETE.equals(errandEvent.getEventType())) {
			deleteProcessInstances(errandEvent);
			return;
		}
		requireEventFields(errandEvent);
		final var processType = findProcessType(errandEvent.getProcessKey());

		final var instances = operatonIntegration.findProcessInstances(errandEvent.getErrandId(), errandEvent.getProcessKey());
		if (instances.isEmpty()) {
			processType.ifPresentOrElse(type -> startProcessWhenAllowed(municipalityId, namespace, errandEvent, type),
				() -> LOG.info("Errand {} carries no process key, so there is no process to start", sanitizeForLogging(errandEvent.getErrandId())));
			return;
		}
		if (EVENT_TYPE_UPDATE.equals(errandEvent.getEventType()) && givesStuckTasksANewAttempt(errandEvent.getEventSubType())) {
			instances.forEach(instance -> retryStuckTasks(errandEvent, instance.getId()));
		}
		correlateMessage(municipalityId, namespace, errandEvent, instances);
	}

	private static void requireEventFields(final ErrandEvent errandEvent) {
		if (SUB_TYPE_DECISION.equalsIgnoreCase(errandEvent.getEventSubType()) && errandEvent.getDecision() == null) {
			throw Problem.valueOf(BAD_REQUEST, "A decision event must carry the decision");
		}
	}

	/** Empty for an event without a process key. A key that matches no process is wrong on every delivery. */
	private static Optional<ProcessType> findProcessType(final String processKey) {
		if (!hasText(processKey)) {
			return Optional.empty();
		}
		return Optional.of(ProcessType.fromKey(processKey)
			.orElseThrow(() -> Problem.valueOf(UNPROCESSABLE_CONTENT, "Process key '%s' matches no known process".formatted(processKey))));
	}

	// A start that finds the instance still there resumes it.
	private static boolean givesStuckTasksANewAttempt(final String eventSubType) {
		return SUB_TYPE_ERRAND.equalsIgnoreCase(eventSubType) || SUB_TYPE_DECISION.equalsIgnoreCase(eventSubType) || SUB_TYPE_PROCESS.equalsIgnoreCase(eventSubType);
	}

	// A case worker who corrected the errand, decided it or started it again gets the step that stood on an incident tried
	// once more. It runs
	// before the correlation, which answers 409 when that step still holds the instance. A failure here costs only the
	// retry.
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

	private void startProcessWhenAllowed(final String municipalityId, final String namespace, final ErrandEvent errandEvent, final ProcessType processType) {
		if (!errandEvent.isStartAllowed()) {
			LOG.info("Event {} on errand {} is not allowed to start a process", sanitizeForLogging(errandEvent.getEventId()), sanitizeForLogging(errandEvent.getErrandId()));
			return;
		}

		final var startVariables = toProcessVariables(errandEvent.getStartVariables());
		requireStartVariables(processType, startVariables);

		final var errandId = errandEvent.getErrandId();
		final var instance = operatonIntegration.startProcess(municipalityId, namespace, errandId, processType.getKey(), startVariables);

		LOG.info("Started process {} as instance {} for errand {}", sanitizeForLogging(processType.getKey()), sanitizeForLogging(instance.getId()),
			sanitizeForLogging(errandId));

		if (deleteDuplicateInstances(errandId, processType.getKey()).contains(instance.getId())) {
			LOG.info("Process instance {} of errand {} was a duplicate start and is deleted", sanitizeForLogging(instance.getId()), sanitizeForLogging(errandId));
			return;
		}
		processReportService.reportStarted(
			new ReportTarget(municipalityId, namespace, errandId, instance.getId(), processType.getKey(), null), instance.getDefinitionId());
	}

	/**
	 * Two deliveries of a start can both find no instance and both start one. Each then keeps the instance with the least
	 * id and deletes the others, so both arrive at the same one. Returns the ids deleted.
	 */
	private List<String> deleteDuplicateInstances(final String errandId, final String processKey) {
		final var duplicateIds = operatonIntegration.findProcessInstances(errandId, processKey).stream()
			.map(ProcessInstanceDto::getId)
			.sorted()
			.skip(1)
			.toList();
		duplicateIds.forEach(operatonIntegration::deleteProcessInstance);
		return duplicateIds;
	}

	/** The variables the model reads at start, by their process variable names. A variable the event lacks is null. */
	private static Map<String, String> toProcessVariables(final StartVariables startVariables) {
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
	private static void requireStartVariables(final ProcessType processType, final Map<String, String> processVariables) {
		final var required = new ArrayList<>(List.of(PROCESS_VARIABLE_APPLICANT, PROCESS_VARIABLE_APPLICATION_MONTH));
		if (processType.needsSsbtekWindow()) {
			required.addAll(List.of(PROCESS_VARIABLE_FROM_DATE, PROCESS_VARIABLE_TO_DATE));
		}
		final var missing = required.stream().filter(name -> !hasText(processVariables.get(name))).toList();
		if (!missing.isEmpty()) {
			throw Problem.valueOf(BAD_REQUEST, "Process '%s' needs start variables %s".formatted(processType.getKey(), missing));
		}
	}

	private void correlateMessage(final String municipalityId, final String namespace, final ErrandEvent errandEvent, final List<ProcessInstanceDto> instances) {
		toMessageName(errandEvent).ifPresent(messageName -> instances.forEach(instance -> {
			operatonIntegration.correlateMessage(messageName, errandEvent.getErrandId(), instance.getId(), toMessageVariables(errandEvent));
			LOG.info("Correlated '{}' for errand {} to process instance {}", sanitizeForLogging(messageName), sanitizeForLogging(errandEvent.getErrandId()),
				sanitizeForLogging(instance.getId()));
			processReportService.reportCompletedOrWaitState(
				new ReportTarget(municipalityId, namespace, errandEvent.getErrandId(), instance.getId(), instance.getDefinitionKey(), null), instance.getDefinitionId());
		}));
	}

	private static Optional<String> toMessageName(final ErrandEvent errandEvent) {
		final var subType = errandEvent.getEventSubType();
		if (SUB_TYPE_DECISION.equalsIgnoreCase(subType)) {
			return Optional.of(MESSAGE_PAYMENT_DECISION_RECEIVED);
		}
		if (SUB_TYPE_WITHDRAWN.equalsIgnoreCase(subType)) {
			return Optional.of(MESSAGE_ERRAND_WITHDRAWN);
		}
		// Nothing in the models waits for any other change of the errand.
		return Optional.empty();
	}

	private static Map<String, String> toMessageVariables(final ErrandEvent errandEvent) {
		if (SUB_TYPE_DECISION.equalsIgnoreCase(errandEvent.getEventSubType())) {
			return Map.of(PROCESS_VARIABLE_PAYMENT_DECISION, errandEvent.getDecision());
		}
		return Map.of();
	}
}
