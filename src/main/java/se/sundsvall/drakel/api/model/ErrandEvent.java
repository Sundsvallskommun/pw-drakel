package se.sundsvall.drakel.api.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.OffsetDateTime;
import java.util.Objects;
import se.sundsvall.dept44.common.validators.annotation.OneOf;
import se.sundsvall.dept44.common.validators.annotation.ValidUuid;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

@Schema(description = "An event on a financial assistance errand, published by api-service-caremanagement")
public class ErrandEvent {

	@Schema(description = "Id of the event, unique per published event", example = "3f2b91c4-7d5e-4a10-9c33-8e6b2f0a1d77", requiredMode = REQUIRED)
	@NotBlank
	private String eventId;

	@Schema(description = "What happened to the errand", allowableValues = {
		"CREATE", "UPDATE", "DELETE"
	}, requiredMode = REQUIRED)
	@OneOf({
		"CREATE", "UPDATE", "DELETE"
	})
	private String eventType;

	@Schema(description = "What kind of change it was: ERRAND, DECISION, WITHDRAWN, or PROCESS when the errand is started again", example = "DECISION")
	private String eventSubType;

	@Schema(description = "api-service-caremanagement errand ID", example = "f0882f1d-06bc-47fd-b017-1d8307f5ce95", requiredMode = REQUIRED)
	@ValidUuid
	private String errandId;

	@Schema(description = "Key of the process to start for the errand, by its type", example = "rakel-ekonomiskt-bistand-ateransokan")
	private String processKey;

	@Schema(description = """
		Whether this event may start a new process instance. The sender works it out, since a process that already ran to
		its end is invisible to this service. Read as false when absent.
		""")
	private boolean startAllowed;

	@Schema(description = "The variables the process reads at start, sent with the event that may start it")
	@Valid
	private StartVariables startVariables;

	@Schema(description = "The case worker's decision, set only when eventSubType is DECISION", example = "APPROVED", allowableValues = {
		"APPROVED", "REJECTED"
	})
	@OneOf(value = {
		"APPROVED", "REJECTED"
	}, nullable = true)
	private String decision;

	@Schema(description = "When the event occurred", example = "2026-08-19T09:12:03.221+02:00")
	private OffsetDateTime occurredAt;

	public static ErrandEvent create() {
		return new ErrandEvent();
	}

	public String getEventId() {
		return eventId;
	}

	public void setEventId(final String eventId) {
		this.eventId = eventId;
	}

	public ErrandEvent withEventId(final String eventId) {
		this.eventId = eventId;
		return this;
	}

	public String getEventType() {
		return eventType;
	}

	public void setEventType(final String eventType) {
		this.eventType = eventType;
	}

	public ErrandEvent withEventType(final String eventType) {
		this.eventType = eventType;
		return this;
	}

	public String getEventSubType() {
		return eventSubType;
	}

	public void setEventSubType(final String eventSubType) {
		this.eventSubType = eventSubType;
	}

	public ErrandEvent withEventSubType(final String eventSubType) {
		this.eventSubType = eventSubType;
		return this;
	}

	public String getErrandId() {
		return errandId;
	}

	public void setErrandId(final String errandId) {
		this.errandId = errandId;
	}

	public ErrandEvent withErrandId(final String errandId) {
		this.errandId = errandId;
		return this;
	}

	public String getProcessKey() {
		return processKey;
	}

	public void setProcessKey(final String processKey) {
		this.processKey = processKey;
	}

	public ErrandEvent withProcessKey(final String processKey) {
		this.processKey = processKey;
		return this;
	}

	public boolean isStartAllowed() {
		return startAllowed;
	}

	public void setStartAllowed(final boolean startAllowed) {
		this.startAllowed = startAllowed;
	}

	public ErrandEvent withStartAllowed(final boolean startAllowed) {
		this.startAllowed = startAllowed;
		return this;
	}

	public StartVariables getStartVariables() {
		return startVariables;
	}

	public void setStartVariables(final StartVariables startVariables) {
		this.startVariables = startVariables;
	}

	public ErrandEvent withStartVariables(final StartVariables startVariables) {
		this.startVariables = startVariables;
		return this;
	}

	public String getDecision() {
		return decision;
	}

	public void setDecision(final String decision) {
		this.decision = decision;
	}

	public ErrandEvent withDecision(final String decision) {
		this.decision = decision;
		return this;
	}

	public OffsetDateTime getOccurredAt() {
		return occurredAt;
	}

	public void setOccurredAt(final OffsetDateTime occurredAt) {
		this.occurredAt = occurredAt;
	}

	public ErrandEvent withOccurredAt(final OffsetDateTime occurredAt) {
		this.occurredAt = occurredAt;
		return this;
	}

	@Override
	public boolean equals(final Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof final ErrandEvent that)) {
			return false;
		}
		return Objects.equals(eventId, that.eventId) && Objects.equals(eventType, that.eventType) && Objects.equals(eventSubType, that.eventSubType)
			&& Objects.equals(errandId, that.errandId) && Objects.equals(processKey, that.processKey) && startAllowed == that.startAllowed
			&& Objects.equals(startVariables, that.startVariables) && Objects.equals(decision, that.decision)
			&& Objects.equals(occurredAt, that.occurredAt);
	}

	@Override
	public int hashCode() {
		return Objects.hash(eventId, eventType, eventSubType, errandId, processKey, startAllowed, startVariables, decision, occurredAt);
	}

	@Override
	public String toString() {
		return "ErrandEvent{eventId='%s', eventType='%s', eventSubType='%s', errandId='%s', processKey='%s', startAllowed=%s, startVariables=%s, decision='%s', occurredAt=%s}"
			.formatted(eventId, eventType, eventSubType, errandId, processKey, startAllowed, startVariables, decision, occurredAt);
	}
}
