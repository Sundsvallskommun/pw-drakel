package se.sundsvall.drakel.integration.operaton.configuration;

import org.camunda.bpm.client.ExternalTaskClient;
import org.camunda.bpm.client.backoff.BackoffStrategy;
import org.camunda.bpm.client.backoff.ExponentialErrorBackoffStrategy;
import org.camunda.bpm.client.impl.ExternalTaskClientImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import se.sundsvall.drakel.Application;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = Application.class, properties = {
	"camunda.bpm.client.base-url=http://engine.test/engine-rest",
	"camunda.bpm.client.async-response-timeout=1234",
	"camunda.bpm.client.backoff.initTime=100",
	"camunda.bpm.client.backoff.factor=3",
	"camunda.bpm.client.backoff.maxTime=1000"
})
@ActiveProfiles("junit")
class ExternalTaskClientConfigurationTest {

	@Autowired
	private ExternalTaskClient externalTaskClient;

	@Autowired
	private BackoffStrategy backoffStrategy;

	@Test
	void clientUsesBaseUrlFromConfiguration() {
		final var engineClient = ((ExternalTaskClientImpl) externalTaskClient).getTopicSubscriptionManager().getEngineClient();

		assertThat(engineClient.getBaseUrl()).isEqualTo("http://engine.test/engine-rest");
	}

	@Test
	void clientUsesAsyncResponseTimeoutFromConfiguration() {
		final var engineClient = ((ExternalTaskClientImpl) externalTaskClient).getTopicSubscriptionManager().getEngineClient();

		assertThat(ReflectionTestUtils.getField(engineClient, "asyncResponseTimeout")).isEqualTo(1234L);
	}

	@Test
	void clientUsesExponentialErrorBackoffFromConfiguration() {
		final var topicSubscriptionManager = ((ExternalTaskClientImpl) externalTaskClient).getTopicSubscriptionManager();

		assertThat(ReflectionTestUtils.getField(topicSubscriptionManager, "backoffStrategy")).isSameAs(backoffStrategy);
		assertThat(backoffStrategy).isInstanceOf(ExponentialErrorBackoffStrategy.class);
		assertThat(ReflectionTestUtils.getField(backoffStrategy, "initTime")).isEqualTo(100L);
		assertThat(ReflectionTestUtils.getField(backoffStrategy, "factor")).isEqualTo(3f);
		assertThat(ReflectionTestUtils.getField(backoffStrategy, "maxTime")).isEqualTo(1000L);
	}
}
