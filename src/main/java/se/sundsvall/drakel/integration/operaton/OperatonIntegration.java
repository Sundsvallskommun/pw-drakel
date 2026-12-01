package se.sundsvall.drakel.integration.operaton;

import generated.se.sundsvall.operaton.EvaluateDecisionDto;
import generated.se.sundsvall.operaton.ExecutionDto;
import generated.se.sundsvall.operaton.ExternalTaskDto;
import generated.se.sundsvall.operaton.MessageCorrelationResultWithVariableDto;
import generated.se.sundsvall.operaton.ProcessInstanceDto;
import generated.se.sundsvall.operaton.ProcessInstanceWithVariablesDto;
import generated.se.sundsvall.operaton.RetriesDto;
import generated.se.sundsvall.operaton.VariableValueDto;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static se.sundsvall.drakel.Constants.TENANT_ID_DRAKEL;
import static se.sundsvall.drakel.integration.operaton.mapper.OperatonMapper.toCorrelationMessageDto;
import static se.sundsvall.drakel.integration.operaton.mapper.OperatonMapper.toStartProcessInstanceDto;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

@Component
public class OperatonIntegration {

	private final OperatonClient operatonClient;

	OperatonIntegration(final OperatonClient operatonClient) {
		this.operatonClient = operatonClient;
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
	 * Returns the instance the message reached. The engine refuses a message no step waits for; that is a conflict the
	 * sender can retry, since a step that runs now may wait for the message once it is done.
	 */
	public Optional<String> correlateMessage(final String messageName, final String errandId, final Map<String, String> processVariables) {
		try {
			return operatonClient.correlateMessage(toCorrelationMessageDto(messageName, errandId, processVariables)).stream()
				.findFirst()
				.map(OperatonIntegration::toProcessInstanceId);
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
	private static String toProcessInstanceId(final MessageCorrelationResultWithVariableDto result) {
		return Optional.ofNullable(result.getExecution())
			.map(ExecutionDto::getProcessInstanceId)
			.orElseGet(() -> Optional.ofNullable(result.getProcessInstance())
				.map(ProcessInstanceDto::getId)
				.orElse(null));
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
	 * that matched. A decision the tenant does not have, or inputs the engine refuses, are wrong on every retry.
	 */
	public List<Map<String, Object>> evaluateDecision(final String decisionKey, final Map<String, Object> inputs) {
		final var request = new EvaluateDecisionDto().variables(toVariableValues(inputs));
		try {
			return operatonClient.evaluateDecision(decisionKey, TENANT_ID_DRAKEL, request)
				.orElseThrow(() -> new NonRetryableException("Decision '%s' is not published in tenant %s".formatted(decisionKey, TENANT_ID_DRAKEL)))
				.stream()
				.map(OperatonIntegration::toValues)
				.toList();
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Operaton refused to evaluate decision '%s': %s".formatted(decisionKey, toIncidentText(e)), e);
		}
	}

	// The REST API reads an untyped number as an integer or a double depending on its digits, so every input is typed.
	private static Map<String, VariableValueDto> toVariableValues(final Map<String, Object> inputs) {
		final var variableValues = new HashMap<String, VariableValueDto>();
		inputs.forEach((name, value) -> variableValues.put(name, toVariableValue(name, value)));
		return variableValues;
	}

	private static VariableValueDto toVariableValue(final String name, final Object value) {
		if (value == null) {
			return new VariableValueDto().type("Null");
		}
		if (value instanceof final String text) {
			return new VariableValueDto().type("String").value(text);
		}
		if (value instanceof final Boolean flag) {
			return new VariableValueDto().type("Boolean").value(flag);
		}
		if (value instanceof final BigDecimal amount) {
			return new VariableValueDto().type("Double").value(amount.doubleValue());
		}
		throw new IllegalArgumentException("Decision input '%s' has a type the engine is not sent: %s".formatted(name, value.getClass().getName()));
	}

	private static Map<String, Object> toValues(final Map<String, VariableValueDto> row) {
		final var values = new LinkedHashMap<String, Object>();
		row.forEach((name, variableValue) -> values.put(name, variableValue.getValue()));
		return values;
	}
}
