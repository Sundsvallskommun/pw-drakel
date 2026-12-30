package se.sundsvall.drakel.integration.lifecareintegrator;

import generated.se.sundsvall.lifecareintegrator.ActualisationIntakeResponse;
import generated.se.sundsvall.lifecareintegrator.CreateActualisationIntakeRequest;
import generated.se.sundsvall.lifecareintegrator.PagedPaymentResponse;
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
import static org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT;
import static org.springframework.http.MediaType.APPLICATION_PDF_VALUE;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

/**
 * A client error is an answer about this person and this request, which a retry would only get again, so it raises an
 * incident at once. lifecare-integrator's text is left out of the incident, since there is no telling what it holds.
 * Only the first page of a listing is read.
 */
@Component
public class LifecareIntegratorIntegration {

	static final String NOT_IN_CATALOGUE_MESSAGE = "Lifecare's actualisation catalogue has no entry for one of type '%s', reason '%s', fromWho '%s', organisation '%s' (errand '%s')";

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

	/**
	 * A 422 means Lifecare's catalogue lacks one of the names sent. The incident names all four, which are this service's
	 * own configuration, since the integrator's answer stays out of it.
	 */
	public ActualisationIntakeResponse createActualisationIntake(final String municipalityId, final String errandId, final CreateActualisationIntakeRequest request) {
		try {
			return Optional.ofNullable(lifecareIntegratorClient.createActualisationIntake(errandId, municipalityId, request).getBody())
				.filter(response -> response.getActualisationId() != null)
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Lifecare actualisation for errand '%s' came back without an id".formatted(errandId)));
		} catch (final ClientProblem e) {
			if (isNotInCatalogue(e)) {
				throw new NonRetryableException(NOT_IN_CATALOGUE_MESSAGE.formatted(request.getTypeName(), request.getReasonName(), request.getFromWhoName(), request.getOrganisationName(),
					errandId), e);
			}
			throw new NonRetryableException("Lifecare integrator refused the actualisation intake for errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public void addActualisationAttachment(final String municipalityId, final String errandId, final Integer actualisationId, final String partyId,
		final ActualisationAttachment attachment) {
		final var file = new ByteArrayMultipartFile("file", attachment.fileName(), APPLICATION_PDF_VALUE, attachment.content());
		try {
			lifecareIntegratorClient.addActualisationAttachment(errandId, municipalityId, actualisationId, partyId, attachment.documentType(), attachment.senderType(),
				attachment.title(), attachment.senderName(), file);
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Lifecare integrator refused the attachment on actualisation %d of errand '%s': %s".formatted(actualisationId, errandId, toIncidentText(e)), e);
		}
	}

	private static boolean isNotInCatalogue(final ClientProblem problem) {
		return UNPROCESSABLE_CONTENT.equals(problem.getStatus());
	}
}
