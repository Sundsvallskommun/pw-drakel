package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.PaymentStatusResponse;
import java.util.Optional;
import org.springframework.stereotype.Service;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;

import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toActualisationRequest;
import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toPaymentStatusRequest;

@Service
public class FinancialAssistanceService {

	private final CareManagementIntegration careManagementIntegration;

	FinancialAssistanceService(final CareManagementIntegration careManagementIntegration) {
		this.careManagementIntegration = careManagementIntegration;
	}

	/**
	 * Creates the Lifecare actualisation of the errand through care-management, which records it on the errand. An
	 * actualisation already recorded there is answered instead of a second one, so a retry creates nothing new.
	 */
	public Optional<Integer> createActualisation(final String municipalityId, final String namespace, final String errandId, final String applicant, final String applicationMonth) {
		return careManagementIntegration.createActualisation(municipalityId, namespace, toActualisationRequest(errandId, applicant, applicationMonth));
	}

	/**
	 * Reads whether the errand's own Lifecare payments have gone out. Makes no payment: Draken registers it. Empty when
	 * care-management answers without a body.
	 */
	public Optional<PaymentStatusResponse> checkPaymentStatus(final String municipalityId, final String namespace, final String errandId, final String applicant,
		final String applicationMonth) {
		return careManagementIntegration.checkPaymentStatus(municipalityId, namespace, toPaymentStatusRequest(errandId, applicant, applicationMonth));
	}
}
