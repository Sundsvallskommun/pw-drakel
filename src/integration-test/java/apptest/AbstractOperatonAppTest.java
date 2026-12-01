package apptest;

import com.github.tomakehurst.wiremock.client.WireMock;
import generated.se.sundsvall.operaton.HistoricActivityInstanceDto;
import generated.se.sundsvall.operaton.HistoricProcessInstanceDto;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.camunda.bpm.client.ExternalTaskClient;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import se.sundsvall.dept44.test.AbstractAppTest;
import se.sundsvall.drakel.api.model.ErrandEvent;
import se.sundsvall.drakel.integration.operaton.OperatonClient;
import se.sundsvall.drakel.service.model.ProcessType;
import tools.jackson.databind.json.JsonMapper;

import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static generated.se.sundsvall.operaton.HistoricProcessInstanceDto.StateEnum.COMPLETED;
import static java.time.Duration.ZERO;
import static java.util.Comparator.comparing;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.awaitility.Awaitility.setDefaultPollDelay;
import static org.awaitility.Awaitility.setDefaultPollInterval;
import static org.awaitility.Awaitility.setDefaultTimeout;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.ACCEPTED;
import static se.sundsvall.drakel.Constants.TENANT_ID_DRAKEL;
import static se.sundsvall.drakel.api.model.ErrandEvent.EventType.UPDATE;

/**
 * Base for the integration tests that run a process: points the application at a live Operaton container and carries
 * the helpers for driving and reading the engine.
 */
@TestPropertySource(properties = "camunda.bpm.client.disable-auto-fetching=true")
abstract class AbstractOperatonAppTest extends AbstractAppTest {

	protected static final int DEFAULT_TESTCASE_TIMEOUT_IN_SECONDS = 30;
	protected static final String ERRAND_EVENTS_PATH = "/2281/FINANCIAL_ASSISTANCE/process/errand-events";
	protected static final String REQUEST_FILE = "request.json";

	private static final String TOKEN_PATH = "/api-gateway/token";
	// The external task client's client registration carries no scope, unlike the token requests of the Feign clients
	private static final String EXTERNAL_TASK_CLIENT_TOKEN_REQUEST = "grant_type=client_credentials";
	private static final int EXPECTED_DEPLOYMENTS = ProcessType.values().length;
	// Only the application's own deployments are counted, not those a test makes in the shared engine
	private static final String APPLICATION_DEPLOYMENT_NAMES = "Drakel processes%";
	private static final JsonMapper JSON_MAPPER = JsonMapper.builder().findAndAddModules().build();

	// Pinned rather than :latest, so an upstream release cannot break the build without a change here. Bump deliberately.
	private static final String OPERATON_IMAGE = "operaton/operaton:2.1.3";

	// One engine for the whole JVM, reaped by Testcontainers on exit. "/" answers 302, so the wait is on the REST endpoint.
	@SuppressWarnings("resource")
	private static final GenericContainer<?> OPERATON = new GenericContainer<>(OPERATON_IMAGE)
		.waitingFor(Wait.forHttp("/engine-rest/engine").forStatusCode(200))
		.withExposedPorts(8080);

	@Autowired
	protected OperatonClient operatonClient;

	@Autowired
	private ExternalTaskClient externalTaskClient;

	@DynamicPropertySource
	static synchronized void registerEngine(final DynamicPropertyRegistry registry) {
		if (!OPERATON.isRunning()) {
			OPERATON.start();
		}
		final var baseUrl = "http://localhost:" + OPERATON.getMappedPort(8080) + "/engine-rest";

		registry.add("integration.operaton.url", () -> baseUrl);
		registry.add("camunda.bpm.client.base-url", () -> baseUrl);
	}

	@BeforeEach
	void awaitDeployments() {
		setDefaultPollInterval(500, MILLISECONDS);
		setDefaultPollDelay(ZERO);
		setDefaultTimeout(Duration.ofSeconds(DEFAULT_TESTCASE_TIMEOUT_IN_SECONDS));

		await()
			.ignoreExceptions()
			.atMost(DEFAULT_TESTCASE_TIMEOUT_IN_SECONDS, SECONDS)
			.until(() -> operatonClient.getDeployments(null, APPLICATION_DEPLOYMENT_NAMES, TENANT_ID_DRAKEL).size(), equalTo(EXPECTED_DEPLOYMENTS));
	}

	/** The engine outlives every test class, so whatever the previous one left running is cleared first. */
	@BeforeEach
	void resetSharedEngineState() {
		operatonClient.findProcessInstances(null, null, TENANT_ID_DRAKEL)
			.forEach(instance -> operatonClient.deleteProcessInstance(instance.getId(), false));

		wiremock.resetRequests();
		startExternalTaskClient();
	}

	/**
	 * The external task client asks for its token once, here, after WireMock was reset for the test case; the token
	 * outlives the test class. The stub is set up only then, since a stub no later test case calls fails verification.
	 */
	private void startExternalTaskClient() {
		if (externalTaskClient.isActive()) {
			return;
		}
		wiremock.stubFor(post(urlEqualTo(TOKEN_PATH))
			.atPriority(1)
			.withRequestBody(WireMock.equalTo(EXTERNAL_TASK_CLIENT_TOKEN_REQUEST))
			.willReturn(okJson("""
				{"access_token":"external-task-client-token","token_type":"bearer","expires_in":3600}""")));

		externalTaskClient.start();
	}

	/** Posts the event of the test's request file, which starts the process of the errand, and waits for its instance. */
	protected String startProcess(final String errandId, final String processKey) {
		setupCall()
			.withServicePath(ERRAND_EVENTS_PATH)
			.withHttpMethod(POST)
			.withRequest(REQUEST_FILE)
			.withExpectedResponseStatus(ACCEPTED)
			.withExpectedResponseBodyIsNull()
			.sendRequest();

		await()
			.ignoreExceptions()
			.atMost(DEFAULT_TESTCASE_TIMEOUT_IN_SECONDS, SECONDS)
			.until(() -> operatonClient.findProcessInstances(errandId, processKey, TENANT_ID_DRAKEL).size(), equalTo(1));

		return operatonClient.findProcessInstances(errandId, processKey, TENANT_ID_DRAKEL).getFirst().getId();
	}

	/**
	 * Waits until the decision's catch event is reached, then sends the case worker's decision as care-management would.
	 */
	protected void sendDecision(final String errandId, final String processInstanceId, final ErrandEvent.Decision decision) {
		awaitProcessState(processInstanceId, "handlaggare_decision");
		awaitReport("$[?(@.processStatus == 'WAITING' && @.currentActivityId == 'handlaggare_decision')]");

		setupCall()
			.withServicePath(ERRAND_EVENTS_PATH)
			.withHttpMethod(POST)
			.withRequest(JSON_MAPPER.writeValueAsString(ErrandEvent.create()
				.withEventId(UUID.randomUUID().toString())
				.withEventType(UPDATE)
				.withEventSubType("DECISION")
				.withErrandId(errandId)
				.withDecision(decision)))
			.withExpectedResponseStatus(ACCEPTED)
			.withExpectedResponseBodyIsNull()
			.sendRequest();
	}

	protected void awaitProcessState(final String processInstanceId, final String activityId) {
		await()
			.ignoreExceptions()
			.atMost(DEFAULT_TESTCASE_TIMEOUT_IN_SECONDS, SECONDS)
			.failFast("Wiremock has mismatch!", () -> !wiremock.findNearMissesForUnmatchedRequests().getNearMisses().isEmpty())
			.until(() -> operatonClient.getEventSubscriptions(processInstanceId, null).stream()
				.filter(eventSubscription -> activityId.equals(eventSubscription.getActivityId())).count(), equalTo(1L));
	}

	protected void awaitProcessCompleted(final String processInstanceId) {
		await()
			.ignoreExceptions()
			.atMost(DEFAULT_TESTCASE_TIMEOUT_IN_SECONDS, SECONDS)
			.failFast("Wiremock has mismatch!", () -> !wiremock.findNearMissesForUnmatchedRequests().getNearMisses().isEmpty())
			.until(() -> operatonClient.getHistoricProcessInstance(processInstanceId).map(HistoricProcessInstanceDto::getState).orElse(null), equalTo(COMPLETED));
		awaitReport("$[?(@.processStatus == 'COMPLETED')]");
	}

	/**
	 * A step reports the state it left the process in only after the engine got there, so the report can come after the
	 * engine shows it.
	 */
	private void awaitReport(final String condition) {
		await()
			.atMost(DEFAULT_TESTCASE_TIMEOUT_IN_SECONDS, SECONDS)
			.until(() -> !wiremock.findAll(putRequestedFor(urlPathMatching(".*/processes/[^/]+")).withRequestBody(matchingJsonPath(condition))).isEmpty());
	}

	protected List<HistoricActivityInstanceDto> getProcessInstanceRoute(final String processInstanceId) {
		return operatonClient.getHistoricActivities(processInstanceId).stream()
			.filter(activity -> activity.getEndTime() != null)
			.sorted(comparing(HistoricActivityInstanceDto::getEndTime))
			.toList();
	}
}
