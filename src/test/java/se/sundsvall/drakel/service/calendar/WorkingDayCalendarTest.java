package se.sundsvall.drakel.service.calendar;

import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.service.calendar.WorkingDayCalendar.easterSunday;
import static se.sundsvall.drakel.service.calendar.WorkingDayCalendar.isWorkingDay;
import static se.sundsvall.drakel.service.calendar.WorkingDayCalendar.midsummerEve;
import static se.sundsvall.drakel.service.calendar.WorkingDayCalendar.plusWorkingDays;
import static se.sundsvall.drakel.service.calendar.WorkingDayCalendar.publicHolidays;

class WorkingDayCalendarTest {

	@ParameterizedTest
	@CsvSource({
		"2008, 2008-03-23",
		"2011, 2011-04-24",
		"2024, 2024-03-31",
		"2025, 2025-04-20",
		"2026, 2026-04-05",
		"2027, 2027-03-28"
	})
	void easterSundayFollowsTheGregorianComputus(final int year, final LocalDate easter) {
		assertThat(easterSunday(year)).isEqualTo(easter);
	}

	@Test
	void publicHolidaysOf2026AreTheThirteenOfTheLaw() {
		assertThat(publicHolidays(2026)).containsExactlyInAnyOrder(
			LocalDate.of(2026, 1, 1),
			LocalDate.of(2026, 1, 6),
			LocalDate.of(2026, 4, 3),
			LocalDate.of(2026, 4, 5),
			LocalDate.of(2026, 4, 6),
			LocalDate.of(2026, 5, 1),
			LocalDate.of(2026, 5, 14),
			LocalDate.of(2026, 5, 24),
			LocalDate.of(2026, 6, 6),
			LocalDate.of(2026, 6, 20),
			LocalDate.of(2026, 10, 31),
			LocalDate.of(2026, 12, 25),
			LocalDate.of(2026, 12, 26));
	}

	@Test
	void publicHolidaysThatCoincideCountOnce() {
		assertThat(publicHolidays(2008))
			.hasSize(12)
			.contains(LocalDate.of(2008, 5, 1));
	}

	@ParameterizedTest
	@CsvSource({
		"2025, 2025-06-20",
		"2026, 2026-06-19",
		"2027, 2027-06-25"
	})
	void midsummerEveIsTheFridayBeforeMidsummerDay(final int year, final LocalDate eve) {
		assertThat(midsummerEve(year)).isEqualTo(eve);
	}

	@ParameterizedTest
	@CsvSource({
		"2026-04-03, false",
		"2026-04-06, false",
		"2026-06-19, false",
		"2026-12-24, false",
		"2026-12-31, false",
		"2026-11-07, false",
		"2026-11-08, false",
		"2026-04-07, true",
		"2026-06-22, true",
		"2026-12-23, true"
	})
	void isWorkingDayLeavesOutWeekendsHolidaysAndTheEves(final LocalDate date, final boolean workingDay) {
		assertThat(isWorkingDay(date)).isEqualTo(workingDay);
	}

	@ParameterizedTest(name = "{0} plus 3 working days is {1}")
	@MethodSource("threeDayDeadlines")
	void plusWorkingDaysSkipsEverythingButWorkingDays(final LocalDate from, final LocalDate deadline) {
		assertThat(plusWorkingDays(from, 3)).isEqualTo(deadline);
	}

	private static Stream<Arguments> threeDayDeadlines() {
		return Stream.of(
			Arguments.of(LocalDate.of(2026, 9, 23), LocalDate.of(2026, 9, 28)),
			Arguments.of(LocalDate.of(2026, 4, 2), LocalDate.of(2026, 4, 9)),
			Arguments.of(LocalDate.of(2026, 6, 17), LocalDate.of(2026, 6, 23)),
			Arguments.of(LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 29)),
			Arguments.of(LocalDate.of(2026, 12, 29), LocalDate.of(2027, 1, 5)),
			Arguments.of(LocalDate.of(2026, 4, 4), LocalDate.of(2026, 4, 9)));
	}

	@Test
	void plusZeroWorkingDaysIsTheSameDay() {
		assertThat(plusWorkingDays(LocalDate.of(2026, 12, 24), 0)).isEqualTo(LocalDate.of(2026, 12, 24));
	}
}
