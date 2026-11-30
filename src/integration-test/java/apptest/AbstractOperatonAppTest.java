package apptest;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import se.sundsvall.dept44.test.AbstractAppTest;

import static java.time.Duration.ZERO;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static org.awaitility.Awaitility.setDefaultPollDelay;
import static org.awaitility.Awaitility.setDefaultPollInterval;
import static org.awaitility.Awaitility.setDefaultTimeout;

abstract class AbstractOperatonAppTest extends AbstractAppTest {

	private static final String OPERATON_IMAGE = "operaton/operaton:2.1.3";

	// Static and never stopped, so every test class in the run shares one engine; Ryuk removes it when the JVM exits
	@SuppressWarnings("resource")
	private static final GenericContainer<?> OPERATON = new GenericContainer<>(OPERATON_IMAGE)
		.waitingFor(Wait.forHttp("/engine-rest/engine").forStatusCode(200))
		.withExposedPorts(8080);

	protected RestClient engineRest;

	@DynamicPropertySource
	static synchronized void registerEngineUrl(final DynamicPropertyRegistry registry) {
		if (!OPERATON.isRunning()) {
			OPERATON.start();
		}
		registry.add("camunda.bpm.client.base-url", AbstractOperatonAppTest::toEngineRestUrl);
	}

	@BeforeEach
	void setupEngineRestAndAwaitility() {
		engineRest = RestClient.create(toEngineRestUrl());

		setDefaultPollInterval(500, MILLISECONDS);
		setDefaultPollDelay(ZERO);
		setDefaultTimeout(Duration.ofSeconds(30));
	}

	private static String toEngineRestUrl() {
		return "http://localhost:" + OPERATON.getMappedPort(8080) + "/engine-rest";
	}
}
