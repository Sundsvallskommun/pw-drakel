package se.sundsvall.drakel.integration.lifecareintegrator;

import generated.se.sundsvall.lifecareintegrator.Actualisation;
import generated.se.sundsvall.lifecareintegrator.ActualisationProposal;
import generated.se.sundsvall.lifecareintegrator.CaseService;
import generated.se.sundsvall.lifecareintegrator.Caseworker;
import generated.se.sundsvall.lifecareintegrator.CreateActualisationRequest;
import generated.se.sundsvall.lifecareintegrator.CreateResponse;
import generated.se.sundsvall.lifecareintegrator.PagedActualisationResponse;
import generated.se.sundsvall.lifecareintegrator.PagedPaymentResponse;
import generated.se.sundsvall.lifecareintegrator.PagedServiceResponse;
import generated.se.sundsvall.lifecareintegrator.Payment;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.lifecareintegrator.model.ActualisationAttachment;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.MediaType.APPLICATION_PDF_VALUE;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

/**
 * A client error is an answer about this person and this request, which a retry would only get again, so it raises an
 * incident at once. lifecare-integrator's text is left out of the incident, since there is no telling what it holds.
 * Only the first page of a listing is read.
 */
@Component
public class LifecareIntegratorIntegration {

	private final LifecareIntegratorClient lifecareIntegratorClient;

	LifecareIntegratorIntegration(final LifecareIntegratorClient lifecareIntegratorClient) {
		this.lifecareIntegratorClient = lifecareIntegratorClient;
	}

	public List<Payment> getPayments(final String municipalityId, final String errandId, final String partyId, final LocalDate from, final LocalDate to) {
		try {
			return Optional.ofNullable(lifecareIntegratorClient.getPayments(errandId, municipalityId, partyId, from, to).getBody())
				.map(PagedPaymentResponse::getPayments)
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Lifecare payments for errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Lifecare integrator refused the read of payments for errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public List<CaseService> getServices(final String municipalityId, final String errandId, final String partyId, final LocalDate from, final LocalDate to) {
		try {
			return Optional.ofNullable(lifecareIntegratorClient.getServices(errandId, municipalityId, partyId, from, to).getBody())
				.map(PagedServiceResponse::getServices)
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Lifecare services for errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Lifecare integrator refused the read of services for errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public List<Caseworker> getUsers(final String municipalityId, final String errandId, final int limit) {
		try {
			return Optional.ofNullable(lifecareIntegratorClient.getUsers(errandId, municipalityId, limit).getBody())
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Lifecare users for errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Lifecare integrator refused the read of users for errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public List<Actualisation> getActualisations(final String municipalityId, final String errandId, final String partyId, final LocalDate from, final LocalDate to) {
		try {
			return Optional.ofNullable(lifecareIntegratorClient.getActualisations(errandId, municipalityId, partyId, from, to).getBody())
				.map(PagedActualisationResponse::getActualisations)
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Lifecare actualisations for errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Lifecare integrator refused the read of actualisations for errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public ActualisationProposal getActualisationProposal(final String municipalityId, final String errandId, final String partyId) {
		try {
			return Optional.ofNullable(lifecareIntegratorClient.getActualisationProposal(errandId, municipalityId, partyId).getBody())
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Lifecare actualisation proposal for errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Lifecare integrator refused the actualisation proposal for errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	/** An answer without an id is retried: the retry finds the actualisation in Lifecare rather than creating another. */
	public Integer createActualisation(final String municipalityId, final String errandId, final CreateActualisationRequest request) {
		try {
			return Optional.ofNullable(lifecareIntegratorClient.createActualisation(errandId, municipalityId, request).getBody())
				.map(CreateResponse::getId)
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Lifecare actualisation for errand '%s' came back without an id".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Lifecare integrator refused the actualisation for errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public void addActualisationAttachment(final String municipalityId, final String errandId, final Integer actualisationId, final ActualisationAttachment attachment) {
		final var file = new ByteArrayMultipartFile("file", attachment.fileName(), APPLICATION_PDF_VALUE, attachment.content());
		try {
			lifecareIntegratorClient.addActualisationAttachment(errandId, municipalityId, actualisationId, attachment.documentType(), attachment.senderType(), attachment.title(),
				attachment.senderName(), file);
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Lifecare integrator refused the attachment on actualisation %d of errand '%s': %s".formatted(actualisationId, errandId, toIncidentText(e)), e);
		}
	}
}
