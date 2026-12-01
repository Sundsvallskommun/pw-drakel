package se.sundsvall.drakel.service;

import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;

import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toNotification;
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

	/**
	 * Notifies the caseworker the errand is assigned to now, read when the step runs, so a reassignment while the process
	 * waited is followed. An errand without an assigned caseworker raises an incident at once; it can be retried once
	 * someone is assigned.
	 */
	public void notifyAssignedCaseworker(final String municipalityId, final String namespace, final String errandId, final String description, final String content,
		final String subType) {
		final var caseworker = Optional.ofNullable(careManagementIntegration.getErrand(municipalityId, namespace, errandId).getAssignedUserId())
			.filter(StringUtils::hasText)
			.orElseThrow(() -> new NonRetryableException("Errand '%s' has no assigned caseworker to notify".formatted(errandId)));

		careManagementIntegration.createNotification(municipalityId, namespace, errandId, toNotification(caseworker, description, content, subType));
	}
}
