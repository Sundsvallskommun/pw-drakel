package se.sundsvall.drakel.integration.caremanagement.model;

/** The body of care-management's draft call that records an actualisation on an errand. */
public record ActualisationRecord(Integer actualisationId, Integer serviceId, String assignedUserId) {
}
