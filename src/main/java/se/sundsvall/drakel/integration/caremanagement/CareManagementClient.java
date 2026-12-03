package se.sundsvall.drakel.integration.caremanagement;

import generated.se.sundsvall.caremanagement.Attachment;
import generated.se.sundsvall.caremanagement.CalculationRequest;
import generated.se.sundsvall.caremanagement.CalculationResponse;
import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.Errand;
import generated.se.sundsvall.caremanagement.ErrandProcessReport;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.caremanagement.HouseholdIdentifiers;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import se.sundsvall.drakel.integration.caremanagement.configuration.CareManagementConfiguration;
import se.sundsvall.drakel.integration.caremanagement.model.ActualisationHolder;
import se.sundsvall.drakel.integration.caremanagement.model.LifecarePaymentClaims;
import se.sundsvall.drakel.integration.caremanagement.model.LifecarePaymentIds;
import se.sundsvall.drakel.integration.caremanagement.model.LifecareServiceLink;

import static org.springframework.http.MediaType.ALL_VALUE;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static se.sundsvall.drakel.integration.caremanagement.configuration.CareManagementConfiguration.CLIENT_ID;

@FeignClient(name = CLIENT_ID, url = "${integration.care-management.url}", configuration = CareManagementConfiguration.class)
@CircuitBreaker(name = CLIENT_ID)
public interface CareManagementClient {

	@GetMapping(path = "/{municipalityId}/{namespace}/errands/{errandId}", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<Errand> getErrand(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId);

	@PatchMapping(path = "/{municipalityId}/{namespace}/errands/{errandId}", consumes = APPLICATION_JSON_VALUE, produces = ALL_VALUE)
	ResponseEntity<Void> updateErrand(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId,
		@RequestBody PatchErrand patchErrand);

	@PostMapping(path = "/{municipalityId}/{namespace}/errands/{errandId}/notifications", consumes = APPLICATION_JSON_VALUE, produces = ALL_VALUE)
	ResponseEntity<Void> createNotification(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId,
		@RequestBody Notification notification);

	/** The personal numbers of the household, read when they are needed rather than carried in the process. */
	@GetMapping(path = "/{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/household-identifiers", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<HouseholdIdentifiers> getHouseholdIdentifiers(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId);

	@PostMapping(path = "/{municipalityId}/{namespace}/errands/financial-assistance/calculation/prepare", consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
	ResponseEntity<CalculationResponse> prepareCalculation(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@RequestBody CalculationRequest calculationRequest);

	@GetMapping(path = "/{municipalityId}/{namespace}/errands/financial-assistance/{errandId}", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<FinancialAssistanceView> getFinancialAssistance(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId);

	@GetMapping(path = "/{municipalityId}/{namespace}/errands/{errandId}/decisions", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<List<Decision>> getDecisions(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId);

	@PostMapping(path = "/{municipalityId}/{namespace}/errands/{errandId}/decisions", consumes = APPLICATION_JSON_VALUE, produces = ALL_VALUE)
	ResponseEntity<Void> createDecision(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId,
		@RequestBody Decision decision);

	@GetMapping(path = "/{municipalityId}/{namespace}/errands/{errandId}/attachments", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<List<Attachment>> getAttachments(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId);

	@GetMapping(path = "/{municipalityId}/{namespace}/errands/{errandId}/attachments/{attachmentId}/file", produces = ALL_VALUE)
	ResponseEntity<byte[]> getAttachmentFile(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId,
		@PathVariable String attachmentId);

	@PutMapping(path = "/{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/lifecare/service", consumes = APPLICATION_JSON_VALUE, produces = ALL_VALUE)
	ResponseEntity<Void> linkLifecareService(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId,
		@RequestBody LifecareServiceLink link);

	/** Links nothing: answers which of the payments another errand already holds. */
	@PostMapping(path = "/{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/lifecare/payments/claims",
		consumes = APPLICATION_JSON_VALUE,
		produces = APPLICATION_JSON_VALUE)
	ResponseEntity<LifecarePaymentClaims> getLifecarePaymentClaims(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId,
		@RequestBody LifecarePaymentIds paymentIds);

	/** Links the whole list or nothing. Answers 409 when a payment is already linked to another errand. */
	@PutMapping(path = "/{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/lifecare/payments", consumes = APPLICATION_JSON_VALUE, produces = ALL_VALUE)
	ResponseEntity<Void> linkLifecarePayments(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId,
		@RequestBody LifecarePaymentIds paymentIds);

	/** Answers 404 when no errand holds the actualisation. */
	@GetMapping(path = "/{municipalityId}/{namespace}/errands/financial-assistance/actualisations/{actualisationId}/errand", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<ActualisationHolder> getActualisationHolder(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable Integer actualisationId);

	/** Answers 409 when an earlier attempt already marked the errand. */
	@PostMapping(path = "/{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/actualisation-request", produces = ALL_VALUE)
	ResponseEntity<Void> markActualisationRequested(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId);

	/** Creates the errand's row for the instance on the first report, and replaces its state on every later one. */
	@PutMapping(path = "/{municipalityId}/{namespace}/errands/{errandId}/processes/{processInstanceId}", consumes = APPLICATION_JSON_VALUE, produces = ALL_VALUE)
	ResponseEntity<Void> reportProcess(
		@PathVariable String municipalityId,
		@PathVariable String namespace,
		@PathVariable String errandId,
		@PathVariable String processInstanceId,
		@RequestBody ErrandProcessReport report);
}
