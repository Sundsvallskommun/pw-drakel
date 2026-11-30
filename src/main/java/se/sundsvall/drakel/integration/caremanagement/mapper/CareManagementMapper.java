package se.sundsvall.drakel.integration.caremanagement.mapper;

import generated.se.sundsvall.caremanagement.PatchErrand;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import se.sundsvall.drakel.exception.NonRetryableException;

public final class CareManagementMapper {

	static final String VARIABLE_TITLE = "title";
	static final String VARIABLE_STATUS = "status";
	static final String VARIABLE_DESCRIPTION = "description";
	static final String VARIABLE_PRIORITY = "priority";
	static final String VARIABLE_REPORTER_USER_ID = "reporterUserId";
	static final String VARIABLE_ASSIGNED_USER_ID = "assignedUserId";

	private CareManagementMapper() {}

	/** The fields care-management lets a patch change, each taken from the process variable of the same name when set. */
	public static PatchErrand toPatchErrand(final Map<String, Object> variables) {
		final var patchErrand = new PatchErrand();
		setFromVariable(variables, VARIABLE_TITLE, patchErrand::setTitle);
		setFromVariable(variables, VARIABLE_STATUS, patchErrand::setStatus);
		setFromVariable(variables, VARIABLE_DESCRIPTION, patchErrand::setDescription);
		setFromVariable(variables, VARIABLE_PRIORITY, patchErrand::setPriority);
		setFromVariable(variables, VARIABLE_REPORTER_USER_ID, patchErrand::setReporterUserId);
		setFromVariable(variables, VARIABLE_ASSIGNED_USER_ID, patchErrand::setAssignedUserId);
		return patchErrand;
	}

	// A value of the wrong type comes from the model, so no retry can fix it.
	private static void setFromVariable(final Map<String, Object> variables, final String name, final Consumer<String> setter) {
		Optional.ofNullable(variables.get(name)).ifPresent(value -> {
			if (!(value instanceof final String text)) {
				throw new NonRetryableException("Process variable '%s' is not a string".formatted(name));
			}
			setter.accept(text);
		});
	}
}
