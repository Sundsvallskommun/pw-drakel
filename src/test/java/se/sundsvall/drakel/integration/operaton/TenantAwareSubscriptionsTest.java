package se.sundsvall.drakel.integration.operaton;

import java.util.Map;
import org.camunda.bpm.client.ExternalTaskClient;
import org.camunda.bpm.client.impl.ExternalTaskClientImpl;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.camunda.bpm.client.topic.TopicSubscription;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.ActiveProfiles;
import se.sundsvall.drakel.Application;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.businesslogic.worker.AbstractTaskWorker;

import static java.util.List.of;
import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.Constants.TENANT_ID_DRAKEL;

@SpringBootTest(classes = {
	Application.class, TenantAwareSubscriptionsTest.TestWorker.class
})
@ActiveProfiles("junit")
class TenantAwareSubscriptionsTest {

	// Stands in for the workers until the service has its own, so a subscription is opened for the filter to act on
	@TestConfiguration
	@ExternalTaskSubscription("TenantAwareSubscriptionsTestTask")
	static class TestWorker extends AbstractTaskWorker {

		TestWorker(final FailureHandler failureHandler) {
			super(failureHandler);
		}

		@Override
		protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
			return Map.of();
		}
	}

	@Autowired
	private ExternalTaskClient client;

	/** Read from the subscriptions the client opened, since a tenant set after opening would never reach a fetch. */
	@Test
	void everyOpenedSubscriptionIsScopedToTheTenant() {
		final var subscriptions = ((ExternalTaskClientImpl) client).getTopicSubscriptionManager().getSubscriptions();

		assertThat(subscriptions).extracting(TopicSubscription::getTopicName).containsExactlyInAnyOrder(
			"TenantAwareSubscriptionsTestTask");
		assertThat(subscriptions).allSatisfy(subscription -> assertThat(subscription.getTenantIdIn())
			.as("tenant filter for topic '%s'", subscription.getTopicName())
			.isEqualTo(of(TENANT_ID_DRAKEL)));
	}
}
