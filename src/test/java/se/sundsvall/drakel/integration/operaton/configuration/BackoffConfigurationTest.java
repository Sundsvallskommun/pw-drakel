package se.sundsvall.drakel.integration.operaton.configuration;

import java.util.List;
import org.camunda.bpm.client.backoff.BackoffStrategy;
import org.camunda.bpm.client.backoff.ErrorAwareBackoffStrategy;
import org.camunda.bpm.client.exception.ExternalTaskClientException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class BackoffConfigurationTest {

	@Configuration
	@EnableConfigurationProperties(BackoffProperties.class)
	@Import(BackoffConfiguration.class)
	static class TestConfiguration {
	}

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
		.withUserConfiguration(TestConfiguration.class);

	private static void failFetch(final ErrorAwareBackoffStrategy strategy) {
		strategy.reconfigure(List.of(), new ExternalTaskClientException("fetch failed", null));
	}

	@Test
	void backsOffExponentiallyAfterFailedFetchesUpToMaxTime() {
		contextRunner
			.withPropertyValues("camunda.bpm.client.backoff.initTime=100", "camunda.bpm.client.backoff.factor=3", "camunda.bpm.client.backoff.maxTime=1000")
			.run(context -> {
				final var strategy = (ErrorAwareBackoffStrategy) context.getBean(BackoffStrategy.class);

				assertThat(strategy.calculateBackoffTime()).isZero();
				failFetch(strategy);
				assertThat(strategy.calculateBackoffTime()).isEqualTo(100L);
				failFetch(strategy);
				assertThat(strategy.calculateBackoffTime()).isEqualTo(300L);
				failFetch(strategy);
				assertThat(strategy.calculateBackoffTime()).isEqualTo(900L);
				failFetch(strategy);
				assertThat(strategy.calculateBackoffTime()).isEqualTo(1000L);
			});
	}

	@Test
	void doesNotBackOffAfterSuccessfulFetchWithoutTasks() {
		contextRunner
			.withPropertyValues("camunda.bpm.client.backoff.initTime=100", "camunda.bpm.client.backoff.factor=3", "camunda.bpm.client.backoff.maxTime=1000")
			.run(context -> {
				final var strategy = (ErrorAwareBackoffStrategy) context.getBean(BackoffStrategy.class);

				failFetch(strategy);
				strategy.reconfigure(List.of(), null);

				assertThat(strategy.calculateBackoffTime()).isZero();
			});
	}

	@Test
	void missingInitTimeFailsStartup() {
		contextRunner
			.withPropertyValues("camunda.bpm.client.backoff.factor=3", "camunda.bpm.client.backoff.maxTime=1000")
			.run(context -> assertThat(context).hasFailed()
				.getFailure().rootCause().hasMessageContaining("camunda.bpm.client.backoff").hasMessageContaining("initTime"));
	}

	@Test
	void missingFactorFailsStartup() {
		contextRunner
			.withPropertyValues("camunda.bpm.client.backoff.initTime=100", "camunda.bpm.client.backoff.maxTime=1000")
			.run(context -> assertThat(context).hasFailed()
				.getFailure().rootCause().hasMessageContaining("camunda.bpm.client.backoff").hasMessageContaining("factor"));
	}

	@Test
	void missingMaxTimeFailsStartup() {
		contextRunner
			.withPropertyValues("camunda.bpm.client.backoff.initTime=100", "camunda.bpm.client.backoff.factor=3")
			.run(context -> assertThat(context).hasFailed()
				.getFailure().rootCause().hasMessageContaining("camunda.bpm.client.backoff").hasMessageContaining("maxTime"));
	}
}
