package se.sundsvall.drakel.service.model;

/**
 * The errand's actualisation after the create step, created now or already recorded on the errand. Only one created now
 * carries the service and caseworker to record with it.
 */
public record CreatedActualisation(Integer actualisationId, boolean created, Integer serviceId, String assignedUserId) {
}
