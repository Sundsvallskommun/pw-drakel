package se.sundsvall.drakel.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Lifecare catalogue names for an actualisation, which lifecare-integrator matches case- and whitespace-insensitively
 * against the catalogue. {@code type} is for a renewal or supplementary application, {@code newApplicationType} for a
 * new one.
 */
@ConfigurationProperties("lifecare.actualisation")
public record ActualisationProperties(
	String type,
	String newApplicationType,
	String fromWho,
	String reason,
	String organisation) {
}
