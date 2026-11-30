package se.sundsvall.drakel.integration.caremanagement.mapper;

import generated.se.sundsvall.caremanagement.PatchErrand;
import java.util.Map;
import org.junit.jupiter.api.Test;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CareManagementMapperTest {

	@Test
	void toPatchErrandSetsOnlyTheStatusWhenOnlyTheStatusIsSet() {
		final var variables = Map.<String, Object>of("municipalityId", "2281", "namespace", "FINANCIAL_ASSISTANCE", "errandId", "errand-id", "status", "UNDER_REVIEW");

		assertThat(CareManagementMapper.toPatchErrand(variables)).isEqualTo(new PatchErrand().status("UNDER_REVIEW"));
	}

	@Test
	void toPatchErrandSetsEveryFieldCareManagementLetsAPatchChange() {
		final var variables = Map.<String, Object>of(
			"title", "title",
			"status", "GRANTED",
			"description", "description",
			"priority", "HIGH",
			"reporterUserId", "reporter",
			"assignedUserId", "assignee");

		assertThat(CareManagementMapper.toPatchErrand(variables)).isEqualTo(new PatchErrand()
			.title("title")
			.status("GRANTED")
			.description("description")
			.priority("HIGH")
			.reporterUserId("reporter")
			.assignedUserId("assignee"));
	}

	/** Operaton's update-errand took these too, but care-management's patch has no such fields. */
	@Test
	void toPatchErrandLeavesOutWhatCareManagementCannotPatch() {
		final var variables = Map.<String, Object>of("category", "category", "type", "type", "contactReason", "reason", "contactReasonDescription", "text");

		assertThat(CareManagementMapper.toPatchErrand(variables)).isEqualTo(new PatchErrand());
	}

	@Test
	void toPatchErrandRefusesAFieldThatIsNotAString() {
		final var variables = Map.<String, Object>of("status", 42);

		assertThatThrownBy(() -> CareManagementMapper.toPatchErrand(variables))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'status' is not a string");
	}
}
