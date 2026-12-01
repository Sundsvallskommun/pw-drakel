package se.sundsvall.drakel.integration.operaton;

import generated.se.sundsvall.operaton.EvaluateDecisionDto;
import generated.se.sundsvall.operaton.EventSubscriptionDto;
import generated.se.sundsvall.operaton.ExecutionDto;
import generated.se.sundsvall.operaton.ExternalTaskDto;
import generated.se.sundsvall.operaton.MessageCorrelationResultWithVariableDto;
import generated.se.sundsvall.operaton.ProcessInstanceDto;
import generated.se.sundsvall.operaton.ProcessInstanceWithVariablesDto;
import generated.se.sundsvall.operaton.RetriesDto;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.operaton.mapper.OperatonMapper;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static se.sundsvall.drakel.Constants.MESSAGE_ERRAND_WITHDRAWN;
import static se.sundsvall.drakel.Constants.TENANT_ID_DRAKEL;
import static se.sundsvall.drakel.integration.operaton.mapper.OperatonMapper.toCorrelationMessageDto;
import static se.sundsvall.drakel.integration.operaton.mapper.OperatonMapper.toStartProcessInstanceDto;
import static se.sundsvall.drakel.integration.operaton.mapper.OperatonMapper.toVariableValues;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

@Component
public class OperatonIntegration {

	private static final String EVENT_TYPE_MESSAGE = "message";

	private final OperatonClient operatonClient;
	private final ProcessModelCache processModelCache;

	OperatonIntegration(final OperatonClient operatonClient, final ProcessModelCache processModelCache) {
		this.operatonClient = operatonClient;
		this.processModelCache = processModelCache;
	}

	/** Empty for an instance that is no longer running, since the engine keeps no runtime row for one that ended. */
	public Optional<ProcessInstanceDto> findProcessInstance(final String processInstanceId) {
		return operatonClient.getProcessInstance(processInstanceId);
	}

	/**
	 * The catch event the instance waits at for a message. Empty when it waits for none, which means it stands on a step
	 * or a timer. The withdrawal listens wherever the instance stands, so it says nothing about where that is.
	 */
	public Optional<WaitState> findWaitState(final String processInstanceId, final String processDefinitionId) {
		// Sorted because the engine answers in no defined order, and an unchanged wait state must report the same way twice.
		return operatonClient.getEventSubscriptions(processInstanceId, EVENT_TYPE_MESSAGE).stream()
			.filter(subscription -> !MESSAGE_ERRAND_WITHDRAWN.equals(subscription.getEventName()))
			.map(EventSubscriptionDto::getActivityId)
			.filter(Objects::nonNull)
			.sorted()
			.findFirst()
			.map(activityId -> new WaitState(activityId, processModelCache.getActivityName(processDefinitionId, activityId)));
	}

	/** Null when the model gives the element no name. */
	public String getActivityName(final String processDefinitionId, final String activityId) {
		return processModelCache.getActivityName(processDefinitionId, activityId);
	}

	/** The running instances of the errand in tenant DRAKEL, of the given process or, without a key, of any. */
	public List<ProcessInstanceDto> findProcessInstances(final String errandId, final String processKey) {
		try {
			return operatonClient.findProcessInstances(errandId, processKey, TENANT_ID_DRAKEL);
		} catch (final ClientProblem e) {
			throw toGatewayFaultWhenRefused(e);
		}
	}

	public ProcessInstanceWithVariablesDto startProcess(final String municipalityId, final String namespace, final String errandId, final String processKey,
		final Map<String, String> startVariables) {
		try {
			return operatonClient.startProcessWithTenant(processKey, TENANT_ID_DRAKEL, toStartProcessInstanceDto(municipalityId, namespace, errandId, startVariables));
		} catch (final ClientProblem e) {
			throw toGatewayFaultWhenRefused(e);
		}
	}

	/**
	 * Returns the first instance the message reached. The engine refuses a message no step waits for; that is a conflict
	 * the
	 * sender can retry, since a step that runs now may wait for the message once it is done.
	 */
	public Optional<String> correlateMessage(final String messageName, final String errandId, final Map<String, String> processVariables) {
		try {
			return operatonClient.correlateMessage(toCorrelationMessageDto(messageName, errandId, processVariables)).stream()
				.findFirst()
				.flatMap(OperatonIntegration::toProcessInstanceId);
		} catch (final ClientProblem e) {
			if (BAD_REQUEST.equals(e.getStatus())) {
				throw Problem.valueOf(CONFLICT, "No step of the process of errand '%s' waits for message '%s'".formatted(errandId, messageName));
			}
			throw e;
		}
	}

	public void deleteProcessInstance(final String processInstanceId) {
		try {
			operatonClient.deleteProcessInstance(processInstanceId, false);
		} catch (final ClientProblem e) {
			throw toGatewayFaultWhenRefused(e);
		}
	}

	/** Gives every external task of the instance that has no retries left one more attempt. Returns those tasks. */
	public List<ExternalTaskDto> retryStuckExternalTasks(final String processInstanceId) {
		try {
			final var stuckTasks = operatonClient.findExternalTasks(processInstanceId, true);
			stuckTasks.forEach(task -> operatonClient.setExternalTaskRetries(task.getId(), new RetriesDto().retries(1)));
			return stuckTasks;
		} catch (final ClientProblem e) {
			throw toGatewayFaultWhenRefused(e);
		}
	}

	/** An intermediate catch event answers with the execution, a message start event with the instance. */
	private static Optional<String> toProcessInstanceId(final MessageCorrelationResultWithVariableDto result) {
		return Optional.ofNullable(result.getExecution())
			.map(ExecutionDto::getProcessInstanceId)
			.or(() -> Optional.ofNullable(result.getProcessInstance()).map(ProcessInstanceDto::getId));
	}

	/** The engine refusing a request this service built is this service's fault toward the engine, not the sender's. */
	private static RuntimeException toGatewayFaultWhenRefused(final ClientProblem e) {
		if (BAD_REQUEST.equals(e.getStatus())) {
			return Problem.valueOf(BAD_GATEWAY, e.getMessage());
		}
		return e;
	}

	/**
	 * Evaluates the latest version of the decision in tenant DRAKEL, and answers one map of output name to value per rule
	 * that matched. A decision the tenant does not have, or inputs the engine refuses as a bad request, are wrong on every
	 * retry. Any other refusal is retried.
	 */
	public List<Map<String, Object>> evaluateDecision(final String decisionKey, final Map<String, Object> inputs) {
		final var request = new EvaluateDecisionDto().variables(toVariableValues(inputs));
		try {
			return operatonClient.evaluateDecision(decisionKey, TENANT_ID_DRAKEL, request)
				.orElseThrow(() -> new NonRetryableException("Decision '%s' is not published in tenant %s".formatted(decisionKey, TENANT_ID_DRAKEL)))
				.stream()
				.map(OperatonMapper::toOutputValues)
				.toList();
		} catch (final ClientProblem e) {
			if (BAD_REQUEST.equals(e.getStatus())) {
				throw new NonRetryableException("Operaton refused to evaluate decision '%s': %s".formatted(decisionKey, toIncidentText(e)), e);
			}
			throw e;
		}
	}

}
