package apptest;

import java.util.List;
import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.LinkedMultiValueMap;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.dept44.test.annotation.wiremock.WireMockAppTestSuite;
import se.sundsvall.drakel.Application;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.businesslogic.worker.AbstractTaskWorker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.MULTIPART_FORM_DATA;

@WireMockAppTestSuite(files = "classpath:/CompleteTaskIT/", classes = Application.class)
@Import(CompleteTaskIT.GreetingWorker.class)
class CompleteTaskIT extends AbstractOperatonAppTest {

	private static final String PROCESS_FILE = "CompleteTaskIT/__files/test01_workerCompletesItsTask/process.bpmn";
	private static final String PROCESS_KEY = "drakel_it_complete_task";
	private static final String TOPIC = "drakel-it-greeting";
	private static final String REQUEST_ID = "6b1d7c1e-3a54-4f0a-9d3c-2f1a8e0b7c11";
	private static final String GREETING = "Hello from the worker";

	private static final ParameterizedTypeReference<Map<String, Object>> OBJECT = new ParameterizedTypeReference<>() {};
	private static final ParameterizedTypeReference<List<Map<String, Object>>> OBJECTS = new ParameterizedTypeReference<>() {};
	private static final ParameterizedTypeReference<Map<String, Map<String, Object>>> VARIABLES = new ParameterizedTypeReference<>() {};

	@ExternalTaskSubscription(TOPIC)
	static class GreetingWorker extends AbstractTaskWorker {

		GreetingWorker(final FailureHandler failureHandler) {
			super(failureHandler);
		}

		@Override
		protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
			return Map.of("greeting", GREETING, "requestIdDuringRun", RequestId.get());
		}
	}

	@Test
	void test01_workerCompletesItsTask() {
		deployProcess();

		final var processInstanceId = startProcess();

		await().until(() -> getVariables(processInstanceId).containsKey("greeting"));
		assertThat(getVariables(processInstanceId))
			.containsEntry("greeting", Map.of("type", "String", "value", GREETING, "valueInfo", Map.of()))
			.containsEntry("requestIdDuringRun", Map.of("type", "String", "value", REQUEST_ID, "valueInfo", Map.of()));
		assertThat(findByProcessInstance("/external-task", processInstanceId)).isEmpty();
		assertThat(findByProcessInstance("/task", processInstanceId))
			.extracting(task -> task.get("taskDefinitionKey"))
			.containsExactly("await_check");
		verifyAllStubs();
	}

	private void deployProcess() {
		final var body = new LinkedMultiValueMap<String, Object>();
		body.add("deployment-name", PROCESS_KEY);
		body.add("deploy-changed-only", "true");
		body.add("data", new ClassPathResource(PROCESS_FILE));

		engineRest.post()
			.uri("/deployment/create")
			.contentType(MULTIPART_FORM_DATA)
			.body(body)
			.retrieve()
			.toBodilessEntity();
	}

	private String startProcess() {
		final var started = engineRest.post()
			.uri("/process-definition/key/{key}/start", PROCESS_KEY)
			.contentType(APPLICATION_JSON)
			.body(Map.of("variables", Map.of("requestId", Map.of("value", REQUEST_ID, "type", "String"))))
			.retrieve()
			.body(OBJECT);

		return (String) started.get("id");
	}

	private Map<String, Map<String, Object>> getVariables(final String processInstanceId) {
		return engineRest.get()
			.uri("/process-instance/{id}/variables", processInstanceId)
			.retrieve()
			.body(VARIABLES);
	}

	private List<Map<String, Object>> findByProcessInstance(final String path, final String processInstanceId) {
		return engineRest.get()
			.uri(path + "?processInstanceId={id}", processInstanceId)
			.retrieve()
			.body(OBJECTS);
	}
}
