package se.sundsvall.drakel.service.model;

/**
 * The catalogue names one actualisation is assembled with: the type differs between a new application and the others.
 */
public record ActualisationNames(String type, String fromWho, String reason, String organisation) {
}
