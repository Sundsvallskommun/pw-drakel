package se.sundsvall.drakel.integration.caremanagement.mapper;

import generated.se.sundsvall.caremanagement.ActualisationRequest;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import generated.se.sundsvall.caremanagement.PaymentStatusRequest;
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
	static final String VARIABLE_NOTIFICATION_SUB_TYPE = "notificationSubType";

	// Shown in Draken as the sender of the notification, as when api-service-operaton raised it.
	static final String NOTIFICATION_CREATED_BY = "Rakel";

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

	public static ActualisationRequest toActualisationRequest(final String errandId, final String applicant, final String applicationMonth) {
		return new ActualisationRequest()
			.errandId(errandId)
			.applicant(applicant)
			.applicationMonth(applicationMonth);
	}

	public static PaymentStatusRequest toPaymentStatusRequest(final String errandId, final String applicant, final String applicationMonth) {
		return new PaymentStatusRequest()
			.errandId(errandId)
			.applicant(applicant)
			.applicationMonth(applicationMonth);
	}

	/** A subtype care-management does not know comes from the model, so no retry can fix it. Without one it is SYSTEM. */
	public static Notification toNotification(final String ownerId, final String description, final String content, final String subType) {
		return new Notification()
			.ownerId(ownerId)
			.createdBy(NOTIFICATION_CREATED_BY)
			.type(Notification.TypeEnum.CREATE)
			.subType(Optional.ofNullable(subType).map(CareManagementMapper::toSubType).orElse(Notification.SubTypeEnum.SYSTEM))
			.description(description)
			.content(content);
	}

	private static Notification.SubTypeEnum toSubType(final String subType) {
		try {
			return Notification.SubTypeEnum.fromValue(subType);
		} catch (final IllegalArgumentException e) {
			throw new NonRetryableException("Process variable '%s' is not a notification subtype: %s".formatted(VARIABLE_NOTIFICATION_SUB_TYPE, subType), e);
		}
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
