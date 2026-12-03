package se.sundsvall.drakel.configuration;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Swedish time: working days and payment deadlines are Swedish dates, while the containers run on UTC. */
@Configuration
public class ClockConfiguration {

	public static final ZoneId SWEDISH_TIME = ZoneId.of("Europe/Stockholm");

	@Bean
	Clock clock() {
		return Clock.system(SWEDISH_TIME);
	}
}
