package se.sundsvall.drakel.service.incomerules;

import java.time.LocalDate;
import java.util.List;

/**
 * The facts that gate caremanagement's day check. A {@code null} field means the agency was not read, which
 * caremanagement treats as a closed gate; an empty or {@code false} one means it answered with nothing.
 */
public record DayCheckFacts(List<DecisionPeriod> economicDecisionPeriods, Integer consumedDays, Boolean allDaysConsumed) {

	public record DecisionPeriod(LocalDate from, LocalDate to) {
	}
}
