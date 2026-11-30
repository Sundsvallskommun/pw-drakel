package se.sundsvall.drakel.integration.operaton.configuration;

import org.camunda.bpm.client.backoff.BackoffStrategy;
import org.camunda.bpm.client.backoff.ExponentialErrorBackoffStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BackoffConfiguration {

	@Bean
	public BackoffStrategy backoffStrategy(final BackoffProperties properties) {
		return new ExponentialErrorBackoffStrategy(properties.initTime(), properties.factor(), properties.maxTime());
	}
}
