package se.sundsvall.drakel.service.calendar;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.temporal.TemporalAdjusters;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;

/**
 * The municipality's office days: weekdays that are neither an allmän helgdag of lag (1989:253) nor midsommar-, jul- or
 * nyårsafton, which the municipality closes on although the law does not name them.
 */
public final class WorkingDayCalendar {

	private static final MonthDay CHRISTMAS_EVE = MonthDay.of(12, 24);
	private static final MonthDay NEW_YEARS_EVE = MonthDay.of(12, 31);

	private WorkingDayCalendar() {}

	/** The day that falls the given number of working days after {@code from}, {@code from} itself not counted. */
	public static LocalDate plusWorkingDays(final LocalDate from, final int workingDays) {
		var date = from;
		var remaining = workingDays;
		while (remaining > 0) {
			date = date.plusDays(1);
			if (isWorkingDay(date)) {
				remaining--;
			}
		}
		return date;
	}

	static boolean isWorkingDay(final LocalDate date) {
		final var year = date.getYear();
		final var monthDay = MonthDay.from(date);
		return !isWeekend(date.getDayOfWeek())
			&& !publicHolidays(year).contains(date)
			&& !date.equals(midsummerEve(year))
			&& !monthDay.equals(CHRISTMAS_EVE)
			&& !monthDay.equals(NEW_YEARS_EVE);
	}

	/** A set, since two can fall on one day: Kristi himmelsfärd on 1 May when Easter is 23 March, as in 2008. */
	static Set<LocalDate> publicHolidays(final int year) {
		final var easter = easterSunday(year);
		return Stream.of(
			LocalDate.of(year, 1, 1),
			LocalDate.of(year, 1, 6),
			easter.minusDays(2),
			easter,
			easter.plusDays(1),
			LocalDate.of(year, 5, 1),
			easter.plusDays(39),
			easter.plusDays(49),
			LocalDate.of(year, 6, 6),
			midsummerDay(year),
			LocalDate.of(year, 10, 31).with(TemporalAdjusters.nextOrSame(SATURDAY)),
			LocalDate.of(year, 12, 25),
			LocalDate.of(year, 12, 26))
			.collect(Collectors.toUnmodifiableSet());
	}

	static LocalDate midsummerEve(final int year) {
		return midsummerDay(year).minusDays(1);
	}

	private static LocalDate midsummerDay(final int year) {
		return LocalDate.of(year, 6, 20).with(TemporalAdjusters.nextOrSame(SATURDAY));
	}

	/** The anonymous Gregorian algorithm (Meeus/Jones/Butcher). */
	static LocalDate easterSunday(final int year) {
		final var a = year % 19;
		final var b = year / 100;
		final var c = year % 100;
		final var d = b / 4;
		final var e = b % 4;
		final var f = (b + 8) / 25;
		final var g = (b - f + 1) / 3;
		final var h = ((19 * a) + b - d - g + 15) % 30;
		final var i = c / 4;
		final var k = c % 4;
		final var l = (32 + (2 * e) + (2 * i) - h - k) % 7;
		final var m = (a + (11 * h) + (22 * l)) / 451;
		final var month = (h + l - (7 * m) + 114) / 31;
		final var day = ((h + l - (7 * m) + 114) % 31) + 1;
		return LocalDate.of(year, month, day);
	}

	private static boolean isWeekend(final DayOfWeek dayOfWeek) {
		return dayOfWeek == SATURDAY || dayOfWeek == SUNDAY;
	}
}
