package se.sundsvall.drakel.service.incomerules;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * {@code fromComparisonPeriod} is passed on rather than acted on: whether last month already took the income is in
 * Lifecare, which caremanagement can read and this service cannot.
 */
public record ClassifiedIncome(
	SsbtekIncome income,
	@JsonProperty("atgard") String action,
	@JsonProperty("normberakning") String calculation,
	@JsonProperty("varning") boolean warning,
	@JsonProperty("regel") String rule,
	@JsonProperty("jamforelseperiod") boolean fromComparisonPeriod) {

	public ClassifiedIncome(final SsbtekIncome income, final String action, final String calculation,
		final boolean warning, final String rule) {
		this(income, action, calculation, warning, rule, false);
	}
}
