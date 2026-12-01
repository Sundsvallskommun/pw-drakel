package se.sundsvall.drakel.service.incomerules;

import java.math.BigDecimal;

/**
 * {@code changePercent} is {@code null} for a benefit new in the control period, which the exact comparison still warns
 * about; the two sums are shown instead.
 */
public record ChangeWarning(
	String benefit,
	BigDecimal changePercent,
	BigDecimal comparisonSum,
	BigDecimal controlSum,
	String rule) {
}
