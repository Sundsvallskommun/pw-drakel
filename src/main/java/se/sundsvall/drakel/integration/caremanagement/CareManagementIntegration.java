package se.sundsvall.drakel.integration.caremanagement;

import generated.se.sundsvall.caremanagement.PatchErrand;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static se.sundsvall.drakel.util.FailureDescription.describe;

@Component
public class CareManagementIntegration {

	private final CareManagementClient careManagementClient;

	CareManagementIntegration(final CareManagementClient careManagementClient) {
		this.careManagementClient = careManagementClient;
	}

	/**
	 * A client error is an answer about this errand and this patch, which a retry would only get again. care-management's
	 * text is left out of the incident, since there is no telling what it holds.
	 */
	public void updateErrand(final String municipalityId, final String namespace, final String errandId, final PatchErrand patchErrand) {
		try {
			careManagementClient.updateErrand(municipalityId, namespace, errandId, patchErrand);
		} catch (final ClientProblem e) {
			throw new NonRetryableException("Care management refused the update of errand '%s': %s".formatted(errandId, describe(e)), e);
		}
	}
}
