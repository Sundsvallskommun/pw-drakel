package se.sundsvall.drakel.service.incomerules;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * {@code days} is a decimal because SO and FK both send partial days.
 */
public record SsbtekIncome(
	@JsonProperty("forman") String benefit,
	@JsonProperty("delforman") String subBenefit,
	@JsonProperty("beloppstyp") String amountType,
	BigDecimal netAmount,
	LocalDate period,
	@JsonProperty("periodFran") LocalDate periodFrom,
	@JsonProperty("periodTill") LocalDate periodTo,
	@JsonProperty("dagar") BigDecimal days,
	ApplicantRole role,
	String partyId) {

	public SsbtekIncome(final String benefit, final String subBenefit, final String amountType, final BigDecimal netAmount, final LocalDate period,
		final LocalDate periodFrom, final LocalDate periodTo, final BigDecimal days, final ApplicantRole role) {
		this(benefit, subBenefit, amountType, netAmount, period, periodFrom, periodTo, days, role, null);
	}

	public SsbtekIncome toChild(final String childPartyId) {
		return new SsbtekIncome(benefit, subBenefit, amountType, netAmount, period, periodFrom, periodTo, days, ApplicantRole.CHILD, childPartyId);
	}

	/**
	 * The payment date decides the period (verksamheten 2026-09-21). A CSN payment not yet booked has none, and falls
	 * back to the start of the period it covers rather than being lost.
	 */
	@JsonIgnore
	public LocalDate getAttributionDate() {
		if (period != null) {
			return period;
		}
		return periodFrom;
	}

	public SsbtekIncome(final String benefit, final String subBenefit, final String amountType,
		final BigDecimal netAmount, final LocalDate period, final ApplicantRole role) {
		this(benefit, subBenefit, amountType, netAmount, period, null, null, null, role, null);
	}
}
