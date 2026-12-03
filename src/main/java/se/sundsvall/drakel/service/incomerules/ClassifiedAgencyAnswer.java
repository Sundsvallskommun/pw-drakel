package se.sundsvall.drakel.service.incomerules;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * An unknown status code degrades to {@code EJ_KONTROLLERBAR}: absence of data is never evidence of absence of income.
 */
public record ClassifiedAgencyAnswer(
	AgencyAnswer answer,
	@JsonProperty("kvalitet") String quality,
	@JsonProperty("regel") String rule) {

	static final String QUALITY_UNVERIFIABLE = "EJ_KONTROLLERBAR";

	public boolean isUnverifiable() {
		return QUALITY_UNVERIFIABLE.equals(quality);
	}
}
