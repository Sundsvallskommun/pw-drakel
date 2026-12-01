package se.sundsvall.drakel.integration.operaton.mapper;

import generated.se.sundsvall.operaton.CorrelationMessageDto;
import generated.se.sundsvall.operaton.StartProcessInstanceDto;
import generated.se.sundsvall.operaton.VariableValueDto;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import se.sundsvall.dept44.requestid.RequestId;

import static se.sundsvall.drakel.Constants.MESSAGE_ERRAND_WITHDRAWN;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_REQUEST_ID;
import static se.sundsvall.drakel.Constants.TENANT_ID_DRAKEL;

public final class OperatonMapper {

	private static final String TYPE_STRING = "String";
	private static final String TYPE_NULL = "Null";
	private static final String TYPE_BOOLEAN = "Boolean";
	private static final String TYPE_DOUBLE = "Double";

	private OperatonMapper() {}

	/**
	 * The errand's ids, the request id, and the variables the model reads at start. A variable without a value is not sent.
	 */
	public static StartProcessInstanceDto toStartProcessInstanceDto(final String municipalityId, final String namespace, final String errandId,
		final Map<String, String> startVariables) {
		final var variables = toStringVariables(startVariables);
		variables.put(PROCESS_VARIABLE_MUNICIPALITY_ID, toStringVariable(municipalityId));
		variables.put(PROCESS_VARIABLE_NAMESPACE, toStringVariable(namespace));
		variables.put(PROCESS_VARIABLE_ERRAND_ID, toStringVariable(errandId));
		variables.put(PROCESS_VARIABLE_REQUEST_ID, toStringVariable(RequestId.get()));
		return new StartProcessInstanceDto()
			.businessKey(errandId)
			.variables(variables);
	}

	/**
	 * resultEnabled, so the answer names the instance the message reached. The withdrawal reaches every process of the
	 * errand.
	 */
	public static CorrelationMessageDto toCorrelationMessageDto(final String messageName, final String errandId, final Map<String, String> processVariables) {
		return new CorrelationMessageDto()
			.messageName(messageName)
			.businessKey(errandId)
			.tenantId(TENANT_ID_DRAKEL)
			.processVariables(toStringVariables(processVariables))
			.all(MESSAGE_ERRAND_WITHDRAWN.equals(messageName))
			.resultEnabled(true);
	}

	private static Map<String, VariableValueDto> toStringVariables(final Map<String, String> values) {
		final var variables = new HashMap<String, VariableValueDto>();
		values.forEach((name, value) -> {
			if (value != null) {
				variables.put(name, toStringVariable(value));
			}
		});
		return variables;
	}

	private static VariableValueDto toStringVariable(final String value) {
		return new VariableValueDto().type(TYPE_STRING).value(value);
	}

	// The REST API reads an untyped number as an integer or a double depending on its digits, so every input is typed.
	public static Map<String, VariableValueDto> toVariableValues(final Map<String, Object> inputs) {
		final var variableValues = new HashMap<String, VariableValueDto>();
		inputs.forEach((name, value) -> variableValues.put(name, toVariableValue(name, value)));
		return variableValues;
	}

	public static Map<String, Object> toOutputValues(final Map<String, VariableValueDto> row) {
		final var values = new LinkedHashMap<String, Object>();
		row.forEach((name, variableValue) -> values.put(name, variableValue.getValue()));
		return values;
	}

	private static VariableValueDto toVariableValue(final String name, final Object value) {
		if (value == null) {
			return new VariableValueDto().type(TYPE_NULL);
		}
		if (value instanceof final String text) {
			return toStringVariable(text);
		}
		if (value instanceof final Boolean flag) {
			return new VariableValueDto().type(TYPE_BOOLEAN).value(flag);
		}
		if (value instanceof final BigDecimal amount) {
			// The engine has no decimal type; a DMN number input compares as a double.
			return new VariableValueDto().type(TYPE_DOUBLE).value(amount.doubleValue());
		}
		throw new IllegalArgumentException("Decision input '%s' has a type the engine is not sent: %s".formatted(name, value.getClass().getName()));
	}
}
