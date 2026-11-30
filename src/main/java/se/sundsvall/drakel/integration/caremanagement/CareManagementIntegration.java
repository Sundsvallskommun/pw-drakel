package se.sundsvall.drakel.integration.caremanagement;

import generated.se.sundsvall.caremanagement.ActualisationRequest;
import generated.se.sundsvall.caremanagement.ActualisationResponse;
import generated.se.sundsvall.caremanagement.Errand;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import generated.se.sundsvall.caremanagement.PaymentStatusRequest;
import generated.se.sundsvall.caremanagement.PaymentStatusResponse;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static se.sundsvall.drakel.util.FailureDescription.describe;

/**
 * A client error is an answer about this errand and this request, which a retry would only get again, so it raises an
 * incident at once. care-management's text is left out of the incident, since there is no telling what it holds.
 */
@Component
public class CareManagementIntegration {

	private final CareManagementClient careManagementClient;

	CareManagementIntegration(final CareManagementClient careManagementClient) {
		this.careManagementClient = careManagementClient;
	}

	public Errand getErrand(final String municipalityId, final String namespace, final String errandId) {
		final var response = refusedAsIncident("read of errand '%s'".formatted(errandId), () -> careManagementClient.getErrand(municipalityId, namespace, errandId));
		return Optional.ofNullable(response.getBody())
			.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Errand '%s' came back without content".formatted(errandId)));
	}

	public void updateErrand(final String municipalityId, final String namespace, final String errandId, final PatchErrand patchErrand) {
		refusedAsIncident("update of errand '%s'".formatted(errandId), () -> careManagementClient.updateErrand(municipalityId, namespace, errandId, patchErrand));
	}

	public void createNotification(final String municipalityId, final String namespace, final String errandId, final Notification notification) {
		refusedAsIncident("notification on errand '%s'".formatted(errandId), () -> careManagementClient.createNotification(municipalityId, namespace, errandId, notification));
	}

	/** Empty when care-management answers without an actualisation id. */
	public Optional<Integer> createActualisation(final String municipalityId, final String namespace, final ActualisationRequest actualisationRequest) {
		final var response = refusedAsIncident("actualisation for errand '%s'".formatted(actualisationRequest.getErrandId()),
			() -> careManagementClient.createActualisation(municipalityId, namespace, actualisationRequest));
		return Optional.ofNullable(response.getBody()).map(ActualisationResponse::getActualisationId);
	}

	/** Empty when care-management answers without a body. */
	public Optional<PaymentStatusResponse> checkPaymentStatus(final String municipalityId, final String namespace, final PaymentStatusRequest paymentStatusRequest) {
		final var response = refusedAsIncident("payment status of errand '%s'".formatted(paymentStatusRequest.getErrandId()),
			() -> careManagementClient.checkPaymentStatus(municipalityId, namespace, paymentStatusRequest));
		return Optional.ofNullable(response.getBody());
	}

	private static <T> ResponseEntity<T> refusedAsIncident(final String request, final Supplier<ResponseEntity<T>> call) {
		try {
			return call.get();
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the %s: %s".formatted(request, describe(e)), e);
		}
	}
}
