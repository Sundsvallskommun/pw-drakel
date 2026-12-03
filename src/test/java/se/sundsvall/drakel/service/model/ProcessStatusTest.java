package se.sundsvall.drakel.service.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProcessStatusTest {

	/** The names are sent as they are, and care-management refuses one it does not know. */
	@Test
	void namesTheStatesCareManagementKnows() {
		assertThat(ProcessStatus.values())
			.extracting(ProcessStatus::name)
			.containsExactly("RUNNING", "WAITING", "RETRYING", "COMPLETED", "FAILED");
	}
}
