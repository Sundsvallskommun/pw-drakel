package se.sundsvall.drakel.service.model;

import generated.se.sundsvall.caremanagement.ProcessActivity;
import generated.se.sundsvall.caremanagement.ProcessError;
import java.util.List;
import java.util.Optional;

import static org.apache.commons.lang3.StringUtils.abbreviate;
import static se.sundsvall.drakel.service.model.ProcessStatus.COMPLETED;
import static se.sundsvall.drakel.service.model.ProcessStatus.FAILED;
import static se.sundsvall.drakel.service.model.ProcessStatus.RETRYING;
import static se.sundsvall.drakel.service.model.ProcessStatus.RUNNING;
import static se.sundsvall.drakel.service.model.ProcessStatus.WAITING;

/** The state a process reports to care-management, the activity it stands at, and what a step logged on the way. */
public record ProcessStateReport(
	ProcessStatus status,
	String currentActivityId,
	String currentActivityName,
	ProcessError error,
	List<ProcessActivity> activities) {

	// The lengths the report contract accepts. A longer value is refused, and a refused report is dropped, so it is cut
	// here instead.
	private static final int MAX_ACTIVITY_LENGTH = 255;
	private static final int MAX_ERROR_CODE_LENGTH = 64;
	private static final int MAX_ERROR_MESSAGE_LENGTH = 2048;

	public ProcessStateReport {
		currentActivityId = abbreviate(currentActivityId, MAX_ACTIVITY_LENGTH);
		currentActivityName = abbreviate(currentActivityName, MAX_ACTIVITY_LENGTH);
		activities = Optional.ofNullable(activities).map(List::copyOf).orElseGet(List::of);
	}

	public static ProcessStateReport running(final String activityId, final String activityName) {
		return new ProcessStateReport(RUNNING, activityId, activityName, null, null);
	}

	public static ProcessStateReport waiting(final String activityId, final String activityName) {
		return new ProcessStateReport(WAITING, activityId, activityName, null, null);
	}

	public static ProcessStateReport completed() {
		return new ProcessStateReport(COMPLETED, null, null, null, null);
	}

	public static ProcessStateReport failed(final String code, final String message) {
		return new ProcessStateReport(FAILED, null, null, toError(code, message), null);
	}

	public static ProcessStateReport retrying(final String code, final String message) {
		return new ProcessStateReport(RETRYING, null, null, toError(code, message), null);
	}

	public ProcessStateReport withActivities(final List<ProcessActivity> stepActivities) {
		return new ProcessStateReport(status, currentActivityId, currentActivityName, error, stepActivities);
	}

	private static ProcessError toError(final String code, final String message) {
		return new ProcessError()
			.code(abbreviate(code, MAX_ERROR_CODE_LENGTH))
			.message(abbreviate(message, MAX_ERROR_MESSAGE_LENGTH));
	}
}
