package se.sundsvall.drakel.service.incomerules;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One a-kassa's answer, per organisation because each answers for itself. {@code status} is left raw: the contract
 * defines no codes, so {@code Decision_ssbtekSvarKvalitet} interprets it at runtime.
 */
public record AgencyAnswer(
	@JsonProperty("myndighet") String agency,
	@JsonProperty("organisation") String organisation,
	@JsonProperty("status") String status,
	@JsonProperty("ansokningsuppgiftFinns") boolean applicationInfoPresent,
	@JsonProperty("utbetalningarFinns") boolean paymentsPresent) {
}
