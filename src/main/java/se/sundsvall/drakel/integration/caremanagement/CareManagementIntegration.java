package se.sundsvall.drakel.integration.caremanagement;

import generated.se.sundsvall.caremanagement.ActualisationRequest;
import generated.se.sundsvall.caremanagement.ActualisationResponse;
import generated.se.sundsvall.caremanagement.CalculationRequest;
import generated.se.sundsvall.caremanagement.Errand;
import generated.se.sundsvall.caremanagement.ErrandProcessReport;
import generated.se.sundsvall.caremanagement.HouseholdIdentifiers;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import generated.se.sundsvall.caremanagement.PaymentStatusRequest;
import generated.se.sundsvall.caremanagement.PaymentStatusResponse;
import java.util.Optional;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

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
		try {
			return Optional.ofNullable(careManagementClient.getErrand(municipalityId, namespace, errandId).getBody())
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the read of errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public void updateErrand(final String municipalityId, final String namespace, final String errandId, final PatchErrand patchErrand) {
		try {
			careManagementClient.updateErrand(municipalityId, namespace, errandId, patchErrand);
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the update of errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public void createNotification(final String municipalityId, final String namespace, final String errandId, final Notification notification) {
		try {
			careManagementClient.createNotification(municipalityId, namespace, errandId, notification);
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the notification on errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	/** Empty when care-management answers without an actualisation id. */
	public Optional<Integer> createActualisation(final String municipalityId, final String namespace, final ActualisationRequest actualisationRequest) {
		try {
			return Optional.ofNullable(careManagementClient.createActualisation(municipalityId, namespace, actualisationRequest).getBody())
				.map(ActualisationResponse::getActualisationId);
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the actualisation for errand '%s': %s".formatted(actualisationRequest.getErrandId(), toIncidentText(e)), e);
		}
	}

	public HouseholdIdentifiers getHouseholdIdentifiers(final String municipalityId, final String namespace, final String errandId) {
		try {
			return Optional.ofNullable(careManagementClient.getHouseholdIdentifiers(municipalityId, namespace, errandId).getBody())
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Household of errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the household of errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public void prepareCalculation(final String municipalityId, final String namespace, final CalculationRequest calculationRequest) {
		try {
			careManagementClient.prepareCalculation(municipalityId, namespace, calculationRequest);
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the calculation of errand '%s': %s".formatted(calculationRequest.getErrandId(), toIncidentText(e)), e);
		}
	}

	/** Empty when care-management answers without a body. */
	public Optional<PaymentStatusResponse> checkPaymentStatus(final String municipalityId, final String namespace, final PaymentStatusRequest paymentStatusRequest) {
		try {
			return Optional.ofNullable(careManagementClient.checkPaymentStatus(municipalityId, namespace, paymentStatusRequest).getBody());
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the payment status of errand '%s': %s".formatted(paymentStatusRequest.getErrandId(), toIncidentText(e)), e);
		}
	}

	/** Lets every failure through, a client error included: a report is no step, so a refused one raises no incident. */
	public void reportProcess(final String municipalityId, final String namespace, final String errandId, final String processInstanceId, final ErrandProcessReport report) {
		careManagementClient.reportProcess(municipalityId, namespace, errandId, processInstanceId, report);
	}
}
