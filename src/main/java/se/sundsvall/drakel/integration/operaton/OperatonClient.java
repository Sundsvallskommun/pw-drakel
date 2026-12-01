package se.sundsvall.drakel.integration.operaton;

import feign.form.FormData;
import generated.se.sundsvall.operaton.CorrelationMessageDto;
import generated.se.sundsvall.operaton.DeploymentDto;
import generated.se.sundsvall.operaton.DeploymentWithDefinitionsDto;
import generated.se.sundsvall.operaton.EvaluateDecisionDto;
import generated.se.sundsvall.operaton.EventSubscriptionDto;
import generated.se.sundsvall.operaton.ExternalTaskDto;
import generated.se.sundsvall.operaton.HistoricActivityInstanceDto;
import generated.se.sundsvall.operaton.HistoricProcessInstanceDto;
import generated.se.sundsvall.operaton.MessageCorrelationResultWithVariableDto;
import generated.se.sundsvall.operaton.ProcessDefinitionDiagramDto;
import generated.se.sundsvall.operaton.ProcessInstanceDto;
import generated.se.sundsvall.operaton.ProcessInstanceWithVariablesDto;
import generated.se.sundsvall.operaton.RetriesDto;
import generated.se.sundsvall.operaton.StartProcessInstanceDto;
import generated.se.sundsvall.operaton.VariableValueDto;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import se.sundsvall.drakel.integration.operaton.configuration.OperatonConfiguration;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE;
import static se.sundsvall.drakel.integration.operaton.configuration.OperatonConfiguration.CLIENT_ID;

@FeignClient(
	name = CLIENT_ID,
	url = "${integration.operaton.url}",
	configuration = OperatonConfiguration.class,
	dismiss404 = true)
@CircuitBreaker(name = CLIENT_ID)
public interface OperatonClient {

	/** Empty when the tenant has no decision with the key, which is what dismiss404 turns the 404 into. */
	@PostMapping(path = "decision-definition/key/{key}/tenant-id/{tenantId}/evaluate", produces = APPLICATION_JSON_VALUE, consumes = APPLICATION_JSON_VALUE)
	Optional<List<Map<String, VariableValueDto>>> evaluateDecision(@PathVariable String key, @PathVariable String tenantId, EvaluateDecisionDto evaluateDecisionDto);

	// Parameters missing from the path are sent as multipart form fields by Spring Cloud OpenFeign.
	@PostMapping(path = "deployment/create", produces = APPLICATION_JSON_VALUE, consumes = MULTIPART_FORM_DATA_VALUE)
	DeploymentWithDefinitionsDto deploy(
		@PathVariable("tenant-id") String tenantId,
		@PathVariable("deployment-source") String deploymentSource,
		@PathVariable("deploy-changed-only") Boolean deployChangedOnly,
		@PathVariable("enable-duplicate-filtering") Boolean enableDuplicateFiltering,
		@PathVariable("deployment-name") String deploymentName,
		@PathVariable("deployment-activation-time") OffsetDateTime deploymentActivationTime,
		@PathVariable("data") FormData data);

	@PostMapping(path = "process-definition/key/{key}/tenant-id/{tenantId}/start", produces = APPLICATION_JSON_VALUE, consumes = APPLICATION_JSON_VALUE)
	ProcessInstanceWithVariablesDto startProcessWithTenant(@PathVariable String key, @PathVariable String tenantId, StartProcessInstanceDto startProcessInstanceDto);

	/** One result, except for the withdrawal, which is sent with all=true and answers one per process it reached. */
	@PostMapping(path = "message", consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
	List<MessageCorrelationResultWithVariableDto> correlateMessage(CorrelationMessageDto correlationMessageDto);

	@GetMapping(path = "deployment", produces = APPLICATION_JSON_VALUE)
	List<DeploymentDto> getDeployments(@RequestParam("source") String source, @RequestParam("nameLike") String nameLike, @RequestParam("tenantIdIn") String tenantIdIn);

	/** Empty for an instance that is no longer running, which is what dismiss404 turns the 404 into. */
	@GetMapping(path = "process-instance/{id}", produces = APPLICATION_JSON_VALUE)
	Optional<ProcessInstanceDto> getProcessInstance(@PathVariable String id);

	@GetMapping(path = "process-instance", produces = APPLICATION_JSON_VALUE)
	List<ProcessInstanceDto> findProcessInstances(
		@RequestParam("businessKey") String businessKey,
		@RequestParam("processDefinitionKey") String processDefinitionKey,
		@RequestParam("tenantIdIn") String tenantIdIn);

	@DeleteMapping(path = "process-instance/{id}")
	void deleteProcessInstance(@PathVariable String id, @RequestParam("failIfNotExists") boolean failIfNotExists);

	@GetMapping(path = "history/process-instance/{id}", produces = APPLICATION_JSON_VALUE)
	Optional<HistoricProcessInstanceDto> getHistoricProcessInstance(@PathVariable String id);

	@GetMapping(path = "history/activity-instance", produces = APPLICATION_JSON_VALUE)
	List<HistoricActivityInstanceDto> getHistoricActivities(@RequestParam("processInstanceId") String processInstanceId);

	@GetMapping(path = "event-subscription", produces = APPLICATION_JSON_VALUE)
	List<EventSubscriptionDto> getEventSubscriptions(@RequestParam("processInstanceId") String processInstanceId, @RequestParam("eventType") String eventType);

	@GetMapping(path = "process-definition/{id}/xml", produces = APPLICATION_JSON_VALUE)
	ProcessDefinitionDiagramDto getProcessDefinitionXml(@PathVariable String id);

	@GetMapping(path = "external-task", produces = APPLICATION_JSON_VALUE)
	List<ExternalTaskDto> findExternalTasks(@RequestParam("processInstanceId") String processInstanceId, @RequestParam("noRetriesLeft") boolean noRetriesLeft);

	@PutMapping(path = "external-task/{id}/retries", consumes = APPLICATION_JSON_VALUE)
	void setExternalTaskRetries(@PathVariable String id, RetriesDto retriesDto);
}
