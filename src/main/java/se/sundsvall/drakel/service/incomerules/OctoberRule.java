package se.sundsvall.drakel.service.incomerules;

import java.time.Month;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The business's seasonal rule: an October application warns when someone in the household turns 18, 19 or 20 that
 * year, counted on the birth year alone, whether or not CSN has paid them a study grant. Decided by the business on
 * 2026-12-11.
 */
public final class OctoberRule {

	static final Month APPLICATION_MONTH = Month.OCTOBER;
	static final int YOUNGEST_AGE = 18;
	static final int OLDEST_AGE = 20;

	private OctoberRule() {}

	public static boolean appliesTo(final YearMonth applicationMonth) {
		return (applicationMonth != null) && applicationMonth.getMonth().equals(APPLICATION_MONTH);
	}

	public static boolean hasYouth(final YearMonth applicationMonth, final List<String> personIds) {
		if (!appliesTo(applicationMonth)) {
			return false;
		}
		return Optional.ofNullable(personIds).orElseGet(List::of).stream()
			.flatMap(OctoberRule::toBirthYear)
			.map(birthYear -> applicationMonth.getYear() - birthYear)
			.anyMatch(age -> (age >= YOUNGEST_AGE) && (age <= OLDEST_AGE));
	}

	/**
	 * A coordination number differs from a personal number in the day only, so its first four characters are the year too.
	 */
	private static Stream<Integer> toBirthYear(final String personId) {
		if (Objects.isNull(personId) || (personId.length() < 4) || !personId.substring(0, 4).chars().allMatch(Character::isDigit)) {
			return Stream.empty();
		}
		return Stream.of(Integer.parseInt(personId.substring(0, 4)));
	}
}
