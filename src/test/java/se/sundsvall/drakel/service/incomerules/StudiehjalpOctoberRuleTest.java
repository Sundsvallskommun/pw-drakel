package se.sundsvall.drakel.service.incomerules;

import java.time.Month;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class StudiehjalpOctoberRuleTest {

	private static final YearMonth OCTOBER = YearMonth.of(2026, Month.OCTOBER);

	@ParameterizedTest
	@ValueSource(strings = {
		"200801011234", "200612311234", "20070101T003"
	})
	void findsAYouthBornEighteenToTwentyYearsBeforeTheApplicationYear(final String personId) {
		assertThat(StudiehjalpOctoberRule.hasYouth(OCTOBER, List.of(personId))).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"200901011234", "200512311234"
	})
	void findsNoYouthOutsideEighteenToTwenty(final String personId) {
		assertThat(StudiehjalpOctoberRule.hasYouth(OCTOBER, List.of(personId))).isFalse();
	}

	@Test
	void readsTheBirthYearOfACoordinationNumber() {
		assertThat(StudiehjalpOctoberRule.hasYouth(OCTOBER, List.of("200801611234"))).isTrue();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {
		"20", "abcd01011234"
	})
	void skipsAPersonalNumberWithoutABirthYear(final String personId) {
		assertThat(StudiehjalpOctoberRule.hasYouth(OCTOBER, Arrays.asList(personId, "198001011234"))).isFalse();
	}

	@Test
	void findsTheYouthAmongTheHousehold() {
		assertThat(StudiehjalpOctoberRule.hasYouth(OCTOBER, List.of("198001011234", "200801011234"))).isTrue();
	}

	@Test
	void findsNoYouthWithoutPersonalNumbers() {
		assertThat(StudiehjalpOctoberRule.hasYouth(OCTOBER, null)).isFalse();
	}

	@ParameterizedTest
	@EnumSource(value = Month.class, names = "OCTOBER", mode = EnumSource.Mode.EXCLUDE)
	void findsNoYouthOutsideOctober(final Month month) {
		assertThat(StudiehjalpOctoberRule.hasYouth(YearMonth.of(2026, month), List.of("200801011234"))).isFalse();
	}

	@Test
	void appliesToOctoberOnly() {
		assertThat(StudiehjalpOctoberRule.appliesTo(OCTOBER)).isTrue();
		assertThat(StudiehjalpOctoberRule.appliesTo(YearMonth.of(2026, Month.SEPTEMBER))).isFalse();
		assertThat(StudiehjalpOctoberRule.appliesTo(null)).isFalse();
	}
}
