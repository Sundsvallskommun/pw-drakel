package se.sundsvall.drakel.integration.operaton;

import feign.form.FormData;
import generated.se.sundsvall.operaton.DeploymentWithDefinitionsDto;
import generated.se.sundsvall.operaton.EvaluateDecisionDto;
import generated.se.sundsvall.operaton.VariableValueDto;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

	@PostMapping(path = "deployment/create", produces = APPLICATION_JSON_VALUE, consumes = MULTIPART_FORM_DATA_VALUE)
	DeploymentWithDefinitionsDto deploy(
		@PathVariable("tenant-id") String tenantId,
		@PathVariable("deployment-source") String deploymentSource,
		@PathVariable("deploy-changed-only") Boolean deployChangedOnly,
		@PathVariable("enable-duplicate-filtering") Boolean enableDuplicateFiltering,
		@PathVariable("deployment-name") String deploymentName,
		@PathVariable("deployment-activation-time") OffsetDateTime deploymentActivationTime,
		@PathVariable("data") FormData data);
}
