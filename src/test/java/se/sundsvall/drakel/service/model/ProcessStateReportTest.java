package se.sundsvall.drakel.service.model;

import generated.se.sundsvall.caremanagement.ProcessActivity;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.service.model.ProcessStatus.COMPLETED;
import static se.sundsvall.drakel.service.model.ProcessStatus.FAILED;
import static se.sundsvall.drakel.service.model.ProcessStatus.RETRYING;
import static se.sundsvall.drakel.service.model.ProcessStatus.RUNNING;
import static se.sundsvall.drakel.service.model.ProcessStatus.WAITING;

class ProcessStateReportTest {

	@Test
	void running() {
		final var report = ProcessStateReport.running("activityId", "activityName");

		assertThat(report.status()).isEqualTo(RUNNING);
		assertThat(report.currentActivityId()).isEqualTo("activityId");
		assertThat(report.currentActivityName()).isEqualTo("activityName");
		assertThat(report.error()).isNull();
	}

	@Test
	void waiting() {
		final var report = ProcessStateReport.waiting("activityId", "activityName");

		assertThat(report.status()).isEqualTo(WAITING);
		assertThat(report.currentActivityId()).isEqualTo("activityId");
		assertThat(report.currentActivityName()).isEqualTo("activityName");
		assertThat(report.error()).isNull();
	}

	@Test
	void completed() {
		final var report = ProcessStateReport.completed();

		assertThat(report.status()).isEqualTo(COMPLETED);
		assertThat(report.currentActivityId()).isNull();
		assertThat(report.currentActivityName()).isNull();
		assertThat(report.error()).isNull();
	}

	@Test
	void failed() {
		final var report = ProcessStateReport.failed("INCIDENT", "Timeout");

		assertThat(report.status()).isEqualTo(FAILED);
		assertThat(report.error()).isNotNull();
		assertThat(report.error().getCode()).isEqualTo("INCIDENT");
		assertThat(report.error().getMessage()).isEqualTo("Timeout");
	}

	@Test
	void retrying() {
		final var report = ProcessStateReport.retrying("RETRY", "Timeout");

		assertThat(report.status()).isEqualTo(RETRYING);
		assertThat(report.error()).isNotNull();
		assertThat(report.error().getCode()).isEqualTo("RETRY");
		assertThat(report.error().getMessage()).isEqualTo("Timeout");
	}

	/** A longer value is refused, and a refused report is dropped. */
	@Test
	void cutsTheErrorToWhatTheContractAccepts() {
		final var report = ProcessStateReport.failed("x".repeat(100), "y".repeat(3000));

		assertThat(report.error().getCode()).hasSize(64).endsWith("...");
		assertThat(report.error().getMessage()).hasSize(2048).endsWith("...");
	}

	@Test
	void carriesNoActivitiesUnlessGiven() {
		assertThat(ProcessStateReport.completed().activities()).isEmpty();
	}

	@Test
	void withActivitiesKeepsTheStateAndCarriesTheActivities() {
		final var activity = new ProcessActivity("ARCHIVE", OffsetDateTime.parse("2026-11-10T10:00:00Z"));

		final var report = ProcessStateReport.running("activityId", "activityName").withActivities(List.of(activity));

		assertThat(report).isEqualTo(new ProcessStateReport(RUNNING, "activityId", "activityName", null, List.of(activity)));
		assertThat(report.activities()).containsExactly(activity);
	}

	@Test
	void cutsTheActivityToWhatTheContractAccepts() {
		final var report = ProcessStateReport.running("x".repeat(300), "y".repeat(300));

		assertThat(report.currentActivityId()).hasSize(255).endsWith("...");
		assertThat(report.currentActivityName()).hasSize(255).endsWith("...");
	}
}
