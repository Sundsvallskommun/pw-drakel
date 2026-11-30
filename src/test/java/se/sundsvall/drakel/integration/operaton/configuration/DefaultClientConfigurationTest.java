package se.sundsvall.drakel.integration.operaton.configuration;

import org.camunda.bpm.client.ExternalTaskClient;
import org.camunda.bpm.client.backoff.BackoffStrategy;
import org.camunda.bpm.client.impl.ExternalTaskClientImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import se.sundsvall.drakel.Application;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The values application.yaml gives the client when nothing overrides them.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("junit")
class DefaultClientConfigurationTest {

	@Autowired
	private ExternalTaskClient externalTaskClient;

	@Autowired
	private BackoffStrategy backoffStrategy;

	@Test
	void asyncResponseTimeoutIsFiveSeconds() {
		final var engineClient = ((ExternalTaskClientImpl) externalTaskClient).getTopicSubscriptionManager().getEngineClient();

		assertThat(ReflectionTestUtils.getField(engineClient, "asyncResponseTimeout")).isEqualTo(5000L);
	}

	@Test
	void backoffIsHalfASecondDoubledUpToFifteenSeconds() {
		assertThat(ReflectionTestUtils.getField(backoffStrategy, "initTime")).isEqualTo(500L);
		assertThat(ReflectionTestUtils.getField(backoffStrategy, "factor")).isEqualTo(2f);
		assertThat(ReflectionTestUtils.getField(backoffStrategy, "maxTime")).isEqualTo(15000L);
	}
}
