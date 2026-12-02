package se.sundsvall.drakel.configuration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.configuration.ClockConfiguration.SWEDISH_TIME;

class ClockConfigurationTest {

	@Test
	void theClockKeepsSwedishTime() {
		assertThat(new ClockConfiguration().clock().getZone()).isEqualTo(SWEDISH_TIME);
		assertThat(SWEDISH_TIME.getId()).isEqualTo("Europe/Stockholm");
	}
}
