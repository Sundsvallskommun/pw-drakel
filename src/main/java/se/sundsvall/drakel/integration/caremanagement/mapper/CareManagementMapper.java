package se.sundsvall.drakel.integration.caremanagement.mapper;

import generated.se.sundsvall.caremanagement.ActualisationRequest;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import generated.se.sundsvall.caremanagement.PaymentStatusRequest;
import java.util.Map;
import java.util.Optional;
import se.sundsvall.drakel.exception.NonRetryableException;

import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NOTIFICATION_SUB_TYPE;

public final class CareManagementMapper {

	static final String PROCESS_VARIABLE_TITLE = "title";
	static final String PROCESS_VARIABLE_STATUS = "status";
	static final String PROCESS_VARIABLE_DESCRIPTION = "description";
	static final String PROCESS_VARIABLE_PRIORITY = "priority";
	static final String PROCESS_VARIABLE_REPORTER_USER_ID = "reporterUserId";
	static final String PROCESS_VARIABLE_ASSIGNED_USER_ID = "assignedUserId";

	// Shown in Draken as the sender of the notification, as when api-service-operaton raised it.
	static final String NOTIFICATION_CREATED_BY = "Rakel";

	private CareManagementMapper() {}

	/** The fields care-management lets a patch change, each taken from the process variable of the same name when set. */
	public static PatchErrand toPatchErrand(final Map<String, Object> variables) {
		return new PatchErrand()
			.title(getTextVariable(variables, PROCESS_VARIABLE_TITLE))
			.status(getTextVariable(variables, PROCESS_VARIABLE_STATUS))
			.description(getTextVariable(variables, PROCESS_VARIABLE_DESCRIPTION))
			.priority(getTextVariable(variables, PROCESS_VARIABLE_PRIORITY))
			.reporterUserId(getTextVariable(variables, PROCESS_VARIABLE_REPORTER_USER_ID))
			.assignedUserId(getTextVariable(variables, PROCESS_VARIABLE_ASSIGNED_USER_ID));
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
			throw new NonRetryableException("Process variable '%s' is not a notification subtype: %s".formatted(PROCESS_VARIABLE_NOTIFICATION_SUB_TYPE, subType), e);
		}
	}

	/** Null for a variable the step does not set. A value of another type comes from the model, so no retry can fix it. */
	private static String getTextVariable(final Map<String, Object> variables, final String name) {
		final var value = variables.get(name);
		if (value == null || value instanceof String) {
			return (String) value;
		}
		throw new NonRetryableException("Process variable '%s' is not a string".formatted(name));
	}
}
