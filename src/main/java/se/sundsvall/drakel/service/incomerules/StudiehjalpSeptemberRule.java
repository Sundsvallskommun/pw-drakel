package se.sundsvall.drakel.service.incomerules;

import java.time.Month;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static se.sundsvall.drakel.service.incomerules.SsbtekIncomeExtractor.CSN_STUDIEHJALP;

/**
 * Verksamhetens säsongsregel: an October application warns when studiehjälp was paid in June but not in September.
 * "Slutet av september" is read as all of September, and a planned payment counts (verksamheten 2026-09-22).
 */
public final class StudiehjalpSeptemberRule {

	static final Month APPLICATION_MONTH = Month.OCTOBER;
	static final Month PAID_MONTH = Month.JUNE;
	static final Month EXPECTED_MONTH = Month.SEPTEMBER;

	static final String WARNING = "Studiehjälp utbetalades i juni men utbetalning saknas i september – kontrollera om ungdom ska ha studiehjälp";

	private StudiehjalpSeptemberRule() {}

	public static boolean appliesTo(final YearMonth applicationMonth) {
		return (applicationMonth != null) && applicationMonth.getMonth().equals(APPLICATION_MONTH);
	}

	public static Optional<String> findWarning(final YearMonth applicationMonth, final List<SsbtekIncome> incomes) {
		if (!appliesTo(applicationMonth)) {
			return empty();
		}

		final var studiehjalp = filterStudiehjalp(incomes);
		if (!wasPaidIn(studiehjalp, applicationMonth.getYear(), PAID_MONTH)) {
			return empty();
		}
		if (wasPaidIn(studiehjalp, applicationMonth.getYear(), EXPECTED_MONTH)) {
			return empty();
		}
		return of(WARNING);
	}

	public static YearMonth toFirstMonthToRead(final YearMonth applicationMonth) {
		return YearMonth.of(applicationMonth.getYear(), PAID_MONTH);
	}

	private static List<SsbtekIncome> filterStudiehjalp(final List<SsbtekIncome> incomes) {
		return Optional.ofNullable(incomes).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.filter(income -> CSN_STUDIEHJALP.equalsIgnoreCase(income.benefit()))
			.toList();
	}

	private static boolean wasPaidIn(final List<SsbtekIncome> studiehjalp, final int year, final Month month) {
		return studiehjalp.stream()
			.map(SsbtekIncome::getAttributionDate)
			.filter(Objects::nonNull)
			.anyMatch(date -> (date.getYear() == year) && (date.getMonth() == month));
	}
}
