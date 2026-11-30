package se.sundsvall.drakel.service;

import java.util.Map;
import org.springframework.stereotype.Service;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;

import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toPatchErrand;

@Service
public class ErrandService {

	private final CareManagementIntegration careManagementIntegration;

	ErrandService(final CareManagementIntegration careManagementIntegration) {
		this.careManagementIntegration = careManagementIntegration;
	}

	/** Patches the fields of the errand that the step sets as process variables, and leaves the rest as they are. */
	public void updateErrand(final String municipalityId, final String namespace, final String errandId, final Map<String, Object> variables) {
		careManagementIntegration.updateErrand(municipalityId, namespace, errandId, toPatchErrand(variables));
	}
}
