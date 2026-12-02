package apptest;

import generated.se.sundsvall.operaton.ExternalTaskDto;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import se.sundsvall.dept44.test.annotation.wiremock.WireMockAppTestSuite;
import se.sundsvall.drakel.Application;
import se.sundsvall.drakel.api.model.ErrandEvent;
import tools.jackson.databind.json.JsonMapper;

import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.ACCEPTED;
import static se.sundsvall.drakel.service.model.ProcessType.NEW_APPLICATION;

@DirtiesContext
@WireMockAppTestSuite(files = "classpath:/RetryIncidentIT/", classes = Application.class, sharedContext = false)
class RetryIncidentIT extends AbstractOperatonAppTest {

	private static final String ERRAND_ID = "2a8c5e01-6d93-4f48-b7f2-0c1d3e9b4a67";
	private static final String STUCK_ACTIVITY = "set_status_under_beredning";
	private static final String SLACK_PATH = "/api-messaging/2281/slack";
	private static final JsonMapper JSON_MAPPER = JsonMapper.builder().findAndAddModules().build();

	@Test
	void test001_errandStartedAgainRetriesTheStuckStep() {
		final var processInstanceId = startProcess(ERRAND_ID, NEW_APPLICATION.getKey());
		await()
			.atMost(DEFAULT_TESTCASE_TIMEOUT_IN_SECONDS, SECONDS)
			.until(() -> operatonClient.findExternalTasks(processInstanceId, true).stream()
				.map(ExternalTaskDto::getActivityId)
				.toList(), list -> list.contains(STUCK_ACTIVITY));
		await()
			.atMost(DEFAULT_TESTCASE_TIMEOUT_IN_SECONDS, SECONDS)
			.untilAsserted(() -> wiremock.verify(postRequestedFor(urlPathEqualTo(SLACK_PATH))));

		// The case worker corrects the errand and starts it again
		wiremock.setScenarioState("errand", "corrected");
		setupCall()
			.withServicePath(ERRAND_EVENTS_PATH)
			.withHttpMethod(POST)
			.withRequest(JSON_MAPPER.writeValueAsString(ErrandEvent.create()
				.withEventId(UUID.randomUUID().toString())
				.withEventType("UPDATE")
				.withEventSubType("PROCESS")
				.withErrandId(ERRAND_ID)
				.withProcessKey(NEW_APPLICATION.getKey())
				.withStartAllowed(false)))
			.withExpectedResponseStatus(ACCEPTED)
			.withExpectedResponseBodyIsNull()
			.sendRequest();

		awaitProcessState(processInstanceId, "handlaggare_decision");

		assertThat(operatonClient.findExternalTasks(processInstanceId, true)).isEmpty();
		wiremock.verify(1, postRequestedFor(urlPathEqualTo(SLACK_PATH)));
		verifyAllStubs();
	}
}
