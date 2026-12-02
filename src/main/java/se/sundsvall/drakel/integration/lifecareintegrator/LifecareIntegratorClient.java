package se.sundsvall.drakel.integration.lifecareintegrator;

import generated.se.sundsvall.lifecareintegrator.ActualisationProposal;
import generated.se.sundsvall.lifecareintegrator.Caseworker;
import generated.se.sundsvall.lifecareintegrator.CreateActualisationRequest;
import generated.se.sundsvall.lifecareintegrator.CreateResponse;
import generated.se.sundsvall.lifecareintegrator.PagedActualisationResponse;
import generated.se.sundsvall.lifecareintegrator.PagedPaymentResponse;
import generated.se.sundsvall.lifecareintegrator.PagedServiceResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.time.LocalDate;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import se.sundsvall.drakel.integration.lifecareintegrator.configuration.LifecareIntegratorConfiguration;

import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE;
import static org.springframework.http.MediaType.ALL_VALUE;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE;
import static se.sundsvall.drakel.integration.lifecareintegrator.configuration.LifecareIntegratorConfiguration.CLIENT_ID;
import static se.sundsvall.drakel.integration.lifecareintegrator.configuration.LifecareIntegratorConfiguration.ERRAND_ID_HEADER;

/** Every call names the errand it is made for, so lifecare-integrator can log the access against it. */
@FeignClient(name = CLIENT_ID, url = "${integration.lifecare-integrator.url}", configuration = LifecareIntegratorConfiguration.class)
@CircuitBreaker(name = CLIENT_ID)
public interface LifecareIntegratorClient {

	@GetMapping(path = "/{municipalityId}/payments", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<PagedPaymentResponse> getPayments(
		@RequestHeader(ERRAND_ID_HEADER) String errandId,
		@PathVariable String municipalityId,
		@RequestParam String partyId,
		@RequestParam @DateTimeFormat(iso = DATE) LocalDate from,
		@RequestParam @DateTimeFormat(iso = DATE) LocalDate to);

	@GetMapping(path = "/{municipalityId}/services", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<PagedServiceResponse> getServices(
		@RequestHeader(ERRAND_ID_HEADER) String errandId,
		@PathVariable String municipalityId,
		@RequestParam String partyId,
		@RequestParam @DateTimeFormat(iso = DATE) LocalDate from,
		@RequestParam @DateTimeFormat(iso = DATE) LocalDate to);

	@GetMapping(path = "/{municipalityId}/users", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<List<Caseworker>> getUsers(
		@RequestHeader(ERRAND_ID_HEADER) String errandId,
		@PathVariable String municipalityId,
		@RequestParam Integer limit);

	@GetMapping(path = "/{municipalityId}/actualisations", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<PagedActualisationResponse> getActualisations(
		@RequestHeader(ERRAND_ID_HEADER) String errandId,
		@PathVariable String municipalityId,
		@RequestParam String partyId,
		@RequestParam @DateTimeFormat(iso = DATE) LocalDate from,
		@RequestParam @DateTimeFormat(iso = DATE) LocalDate to);

	@GetMapping(path = "/{municipalityId}/actualisations/proposal", produces = APPLICATION_JSON_VALUE)
	ResponseEntity<ActualisationProposal> getActualisationProposal(
		@RequestHeader(ERRAND_ID_HEADER) String errandId,
		@PathVariable String municipalityId,
		@RequestParam String partyId);

	@PostMapping(path = "/{municipalityId}/actualisations", consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
	ResponseEntity<CreateResponse> createActualisation(
		@RequestHeader(ERRAND_ID_HEADER) String errandId,
		@PathVariable String municipalityId,
		@RequestBody CreateActualisationRequest request);

	@PostMapping(path = "/{municipalityId}/actualisations/{actualisationId}/attachments", consumes = MULTIPART_FORM_DATA_VALUE, produces = ALL_VALUE)
	ResponseEntity<Void> addActualisationAttachment(
		@RequestHeader(ERRAND_ID_HEADER) String errandId,
		@PathVariable String municipalityId,
		@PathVariable Integer actualisationId,
		@RequestPart("documentType") String documentType,
		@RequestPart("senderType") String senderType,
		@RequestPart("title") String title,
		@RequestPart("senderName") String senderName,
		@RequestPart("file") MultipartFile file);
}
