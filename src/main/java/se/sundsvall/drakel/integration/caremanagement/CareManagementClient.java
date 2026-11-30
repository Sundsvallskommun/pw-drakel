package se.sundsvall.drakel.integration.caremanagement;

import generated.se.sundsvall.caremanagement.PatchErrand;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import se.sundsvall.drakel.integration.caremanagement.configuration.CareManagementConfiguration;

import static org.springframework.http.MediaType.ALL_VALUE;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static se.sundsvall.drakel.integration.caremanagement.configuration.CareManagementConfiguration.CLIENT_ID;

@FeignClient(name = CLIENT_ID, url = "${integration.care-management.url}", configuration = CareManagementConfiguration.class)
@CircuitBreaker(name = CLIENT_ID)
public interface CareManagementClient {

	@PatchMapping(path = "/{municipalityId}/{namespace}/errands/{errandId}", consumes = APPLICATION_JSON_VALUE, produces = ALL_VALUE)
	ResponseEntity<Void> updateErrand(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId,
		@RequestBody PatchErrand patchErrand);
}
