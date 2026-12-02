package se.sundsvall.drakel.integration.caremanagement;

import generated.se.sundsvall.caremanagement.Attachment;
import generated.se.sundsvall.caremanagement.CalculationRequest;
import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.Errand;
import generated.se.sundsvall.caremanagement.ErrandProcessReport;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.caremanagement.HouseholdIdentifiers;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.caremanagement.model.ActualisationHolder;
import se.sundsvall.drakel.integration.caremanagement.model.LifecarePaymentIds;
import se.sundsvall.drakel.integration.caremanagement.model.LifecareServiceLink;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;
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

	public FinancialAssistanceView getFinancialAssistance(final String municipalityId, final String namespace, final String errandId) {
		try {
			return Optional.ofNullable(careManagementClient.getFinancialAssistance(municipalityId, namespace, errandId).getBody())
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Financial assistance errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the read of financial assistance errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public List<Decision> getDecisions(final String municipalityId, final String namespace, final String errandId) {
		try {
			return Optional.ofNullable(careManagementClient.getDecisions(municipalityId, namespace, errandId).getBody())
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Decisions of errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the read of the decisions of errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	/** A conflict means another errand already holds what the decision records. */
	public void createDecision(final String municipalityId, final String namespace, final String errandId, final Decision decision) {
		try {
			careManagementClient.createDecision(municipalityId, namespace, errandId, decision);
		} catch (final ClientProblem e) {
			if (isConflict(e)) {
				throw new NonRetryableException("Care management refused the %s decision on errand '%s': another errand holds %s".formatted(decision.getDecisionType(), errandId,
					decision.getValue()), e);
			}
			throw new NonRetryableException("Care management refused the decision on errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public List<Attachment> getAttachments(final String municipalityId, final String namespace, final String errandId) {
		try {
			return Optional.ofNullable(careManagementClient.getAttachments(municipalityId, namespace, errandId).getBody())
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Attachments of errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the read of the attachments of errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	public byte[] getAttachmentFile(final String municipalityId, final String namespace, final String errandId, final String attachmentId) {
		try {
			return Optional.ofNullable(careManagementClient.getAttachmentFile(municipalityId, namespace, errandId, attachmentId).getBody())
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Attachment '%s' of errand '%s' came back without content".formatted(attachmentId, errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the read of attachment '%s' of errand '%s': %s".formatted(attachmentId, errandId, toIncidentText(e)), e);
		}
	}

	public void linkLifecareService(final String municipalityId, final String namespace, final String errandId, final Integer serviceId) {
		try {
			careManagementClient.linkLifecareService(municipalityId, namespace, errandId, new LifecareServiceLink(serviceId));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the Lifecare service of errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	/** The payments of the list another errand already holds. Links nothing. */
	public List<String> getLifecarePaymentsClaimedElsewhere(final String municipalityId, final String namespace, final String errandId, final List<String> paymentIds) {
		try {
			return Optional.ofNullable(careManagementClient.getLifecarePaymentClaims(municipalityId, namespace, errandId, new LifecarePaymentIds(paymentIds)).getBody())
				.map(claims -> Optional.ofNullable(claims.claimedElsewhere()).orElseGet(List::of))
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "Lifecare payment claims of errand '%s' came back without content".formatted(errandId)));
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the Lifecare payment claims of errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	/**
	 * Links the whole list to the errand, or nothing. A conflict, another errand having linked one of them since the
	 * claims were read, is let through to be retried: the retry reads the claims again.
	 */
	public void linkLifecarePayments(final String municipalityId, final String namespace, final String errandId, final List<String> paymentIds) {
		try {
			careManagementClient.linkLifecarePayments(municipalityId, namespace, errandId, new LifecarePaymentIds(paymentIds));
		} catch (final ClientProblem e) {
			if (isConflict(e)) {
				throw e;
			}
			throw new NonRetryableException("Care management refused the Lifecare payments of errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	/** The errand that holds the actualisation, empty when none does. */
	public Optional<String> findActualisationHolder(final String municipalityId, final String namespace, final String errandId, final Integer actualisationId) {
		try {
			return Optional.of(Optional.ofNullable(careManagementClient.getActualisationHolder(municipalityId, namespace, actualisationId).getBody())
				.map(ActualisationHolder::errandId)
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "The holder of actualisation %d came back without content".formatted(actualisationId))));
		} catch (final ClientProblem e) {
			if (NOT_FOUND.equals(e.getStatus())) {
				return Optional.empty();
			}
			throw new NonRetryableException("Care management refused the holder of actualisation %d for errand '%s': %s".formatted(actualisationId, errandId, toIncidentText(e)), e);
		}
	}

	/**
	 * Marks that an actualisation is about to be created for the errand. True when an earlier attempt marked it already.
	 */
	public boolean markActualisationRequested(final String municipalityId, final String namespace, final String errandId) {
		try {
			careManagementClient.markActualisationRequested(municipalityId, namespace, errandId);
			return false;
		} catch (final ClientProblem e) {
			if (isConflict(e)) {
				return true;
			}
			throw new NonRetryableException("Care management refused the actualisation request of errand '%s': %s".formatted(errandId, toIncidentText(e)), e);
		}
	}

	/** Lets every failure through, a client error included: a report is no step, so a refused one raises no incident. */
	public void reportProcess(final String municipalityId, final String namespace, final String errandId, final String processInstanceId, final ErrandProcessReport report) {
		careManagementClient.reportProcess(municipalityId, namespace, errandId, processInstanceId, report);
	}

	private static boolean isConflict(final ClientProblem problem) {
		return CONFLICT.equals(problem.getStatus());
	}
}
