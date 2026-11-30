package se.sundsvall.drakel.integration.operaton;

import generated.se.sundsvall.operaton.EvaluateDecisionDto;
import generated.se.sundsvall.operaton.VariableValueDto;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static se.sundsvall.drakel.Constants.TENANT_ID_DRAKEL;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

@Component
public class OperatonIntegration {

	private final OperatonClient operatonClient;

	OperatonIntegration(final OperatonClient operatonClient) {
		this.operatonClient = operatonClient;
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
		if (value instanceof final Integer number) {
			return new VariableValueDto().type("Integer").value(number);
		}
		if (value instanceof final Long number) {
			return new VariableValueDto().type("Long").value(number);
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
