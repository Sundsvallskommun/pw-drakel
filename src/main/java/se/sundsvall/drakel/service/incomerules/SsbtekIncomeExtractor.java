package se.sundsvall.drakel.service.incomerules;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoField;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import static java.util.Optional.ofNullable;

/**
 * Reads the untyped financial-aid basis defensively: most agencies are SSBTEK XML converted to JSON, where a repeated
 * element arrives as either an object or a list. fk is LEFI JSON, and PM's payments arrive inside it. Amounts are
 * always the payment's own net, never a sum of its rows, and sub-benefit and amount type are only read from a payment
 * with exactly one row. A payment without a readable net amount is skipped, so it is no income.
 */
public final class SsbtekIncomeExtractor {

	private static final String AGENCY_AF = "af";
	private static final String AGENCY_FK = "fk";
	private static final String AGENCY_SO = "so";
	private static final String AGENCY_CSN = "csn";

	private static final String PM_BENEFIT = "PM";
	private static final String PM_BENEFIT_PRELIMINARY = "PM-Prel";

	private static final String CSN_STUDIEMEDEL = "Studiemedel";
	// Without the umlaut: Decision_inkomstRalista keys on this exact string.
	static final String CSN_STUDIEHJALP = "Studiehjalp";
	private static final String CSN_STUDIESTARTSSTOD = "Studiestartsstöd";
	private static final String CSN_OMSTALLNINGSSTUDIESTOD = "Omställningsstudiestöd";

	private static final String KEY_AMOUNT_TYPE = "beloppstyp";

	private SsbtekIncomeExtractor() {}

	public static List<SsbtekIncome> extractIncomes(final Map<String, ?> agencyBasis, final ApplicantRole role) {
		if (agencyBasis == null) {
			return List.of();
		}

		final var fk = asMap(agencyBasis.get(AGENCY_FK));
		final var incomes = new ArrayList<SsbtekIncome>();
		incomes.addAll(extractSocialInsurancePayments(fk, role));
		incomes.addAll(extractPensionAuthorityPayments(fk, role));
		incomes.addAll(extractUnemploymentBenefitPayments(asMap(agencyBasis.get(AGENCY_SO)), role));
		incomes.addAll(extractStudySupportPayments(asMap(agencyBasis.get(AGENCY_CSN)), role));
		return List.copyOf(incomes);
	}

	/**
	 * Both lists can be read without double-counting: a payment leaves {@code preliminarautbetalningar} once it moves to
	 * {@code utbetalningsuppgift}. The amount type is the detail row's {@code beloppstyp}, not the payment's {@code typ}.
	 */
	private static List<SsbtekIncome> extractSocialInsurancePayments(final Map<String, Object> fk, final ApplicantRole role) {
		final var benefitInformation = asMap(fk.get("formansinformation"));
		final var incomes = new ArrayList<SsbtekIncome>();
		incomes.addAll(collectSocialInsurancePayments(asList(benefitInformation.get("utbetalningsuppgift")), role));
		incomes.addAll(collectSocialInsurancePayments(asList(benefitInformation.get("preliminarautbetalningar")), role));
		return incomes;
	}

	private static List<SsbtekIncome> collectSocialInsurancePayments(final List<Object> paymentItems, final ApplicantRole role) {
		final var incomes = new ArrayList<SsbtekIncome>();
		for (final var paymentItem : paymentItems) {
			final var payment = asMap(paymentItem);
			final var amount = toDecimal(asMap(payment.get("nettobelopp")).get("summa"));
			if (amount != null) {
				final var benefitFamily = asMap(payment.get("formansfamilj"));
				final var benefit = ofNullable(toText(benefitFamily.get("beskrivning"))).orElseGet(() -> toText(benefitFamily.get("id")));
				final var details = asList(payment.get("utbetalningsdetalj"));
				final var detail = findOnlyRow(details);
				final var period = asMap(payment.get("period"));
				incomes.add(new SsbtekIncome(
					benefit,
					toDescriptionOrCode(detail.get("forman")),
					toDescriptionOrCode(detail.get(KEY_AMOUNT_TYPE)),
					amount,
					toDate(payment.get("datum")),
					toDate(period.get("fran")),
					toDate(period.get("till")),
					toDecimal(detail.get("dagar")),
					role));
			}
		}
		return incomes;
	}

	/**
	 * A PM payment carries no benefit name, so it is fixed per list to the strings the DMN tables key on. Unlike FK,
	 * {@code nettobelopp} is a plain number and the period keys are {@code from}/{@code tom}.
	 */
	private static List<SsbtekIncome> extractPensionAuthorityPayments(final Map<String, Object> fk, final ApplicantRole role) {
		final var incomes = new ArrayList<SsbtekIncome>();
		incomes.addAll(collectPensionAuthorityPayments(asList(fk.get("utbetalningar")), PM_BENEFIT, role));
		incomes.addAll(collectPensionAuthorityPayments(asList(fk.get("preliminaraUtbetalningar")), PM_BENEFIT_PRELIMINARY, role));
		return incomes;
	}

	private static List<SsbtekIncome> collectPensionAuthorityPayments(final List<Object> paymentItems, final String benefit, final ApplicantRole role) {
		final var incomes = new ArrayList<SsbtekIncome>();
		for (final var paymentItem : paymentItems) {
			final var payment = asMap(paymentItem);
			final var amount = toDecimal(payment.get("nettobelopp"));
			if (amount != null) {
				final var period = asMap(payment.get("utbetalningsperiod"));
				final var row = findOnlyRow(asList(payment.get("utbetalningsrader")));
				incomes.add(new SsbtekIncome(
					benefit,
					toDescriptionOrCode(row.get("utbetalningsforman")),
					toDescriptionOrCode(row.get(KEY_AMOUNT_TYPE)),
					amount,
					toDate(payment.get("utbetalningsdatum")),
					toDate(period.get("from")),
					toDate(period.get("tom")),
					null,
					role));
			}
		}
		return incomes;
	}

	private static List<SsbtekIncome> extractUnemploymentBenefitPayments(final Map<String, Object> so, final ApplicantRole role) {
		final var incomes = new ArrayList<SsbtekIncome>();
		for (final var benefitItem : asList(asMap(so.get("ArbetsloshetsersattningLista")).get("Arbetsloshetsersattning"))) {
			for (final var paymentItem : asList(asMap(benefitItem).get("Utbetalningar"))) {
				final var payment = asMap(paymentItem);
				final var amount = toDecimal(payment.get("NettoEfterSkatt"));
				if (amount != null) {
					incomes.add(new SsbtekIncome("Arbetslöshetsersättning", null, null, amount,
						toDate(payment.get("Utbetalningsdatum")),
						toDate(payment.get("AvserFrom")), toDate(payment.get("AvserTom")),
						toDecimal(payment.get("Ersattningsdagar")), role));
				}
			}
		}
		return incomes;
	}

	/** Planned payments are included as well as paid ones: a payment planned for the control period is its income. */
	private static List<SsbtekIncome> extractStudySupportPayments(final Map<String, Object> csn, final ApplicantRole role) {
		final var incomes = new ArrayList<SsbtekIncome>();
		for (final var personItem : asList(asMap(csn.get("Personer")).get("Person"))) {
			final var person = asMap(personItem);
			incomes.addAll(collectStudySupportPayments(person.get("Studiemedel"), CSN_STUDIEMEDEL, role));
			incomes.addAll(collectStudySupportPayments(person.get("Studiehjalp"), CSN_STUDIEHJALP, role));
			incomes.addAll(collectStudySupportPayments(person.get("Studiestartsstod"), CSN_STUDIESTARTSSTOD, role));
			incomes.addAll(collectStudySupportPayments(person.get("Omstallningsstudiestod"), CSN_OMSTALLNINGSSTUDIESTOD, role));
		}
		return incomes;
	}

	private static List<SsbtekIncome> collectStudySupportPayments(final Object supportTree, final String benefit, final ApplicantRole role) {
		final var incomes = new ArrayList<SsbtekIncome>();
		for (final var studySupportCaseItem : asList(asMap(asMap(supportTree).get("Arenden")).get("Arende"))) {
			final var studySupportCase = asMap(studySupportCaseItem);
			final var subBenefit = ofNullable(toText(studySupportCase.get("klartext"))).orElseGet(() -> toText(studySupportCase.get("stodform")));
			final var plan = asMap(studySupportCase.get("UtbetalningsPlan"));
			for (final var paymentItem : asList(plan.get("Utbetalning"))) {
				final var payment = asMap(paymentItem);
				final var amount = toDecimal(payment.get("totbelopp"));
				if (amount != null) {
					final var weeks = asList(asMap(payment.get("Utbetaldatider")).get("Utbetaldtid"));
					incomes.add(new SsbtekIncome(
						benefit,
						subBenefit,
						findStudySupportAmountType(weeks),
						amount,
						toCsnDate(payment.get("utbetdatum")),
						findEarliestWeekStart(weeks),
						findLatestWeekEnd(weeks),
						null,
						role));
				}
			}
		}
		return incomes;
	}

	private static String findStudySupportAmountType(final List<Object> weeks) {
		final var allAmounts = new ArrayList<Object>();
		for (final var weekItem : weeks) {
			allAmounts.addAll(asList(asMap(asMap(weekItem).get("Beloppen")).get("Belopp")));
		}
		final var row = findOnlyRow(allAmounts);
		return ofNullable(toText(row.get("klartext"))).orElseGet(() -> toText(row.get(KEY_AMOUNT_TYPE)));
	}

	private static LocalDate findEarliestWeekStart(final List<Object> weeks) {
		return weeks.stream()
			.map(week -> toIsoWeekDate(toText(asMap(week).get("startvecka")), DayOfWeek.MONDAY))
			.filter(Objects::nonNull)
			.min(LocalDate::compareTo)
			.orElse(null);
	}

	private static LocalDate findLatestWeekEnd(final List<Object> weeks) {
		return weeks.stream()
			.map(week -> toIsoWeekDate(toText(asMap(week).get("slutvecka")), DayOfWeek.SUNDAY))
			.filter(Objects::nonNull)
			.max(LocalDate::compareTo)
			.orElse(null);
	}

	/** Separate from the incomes: an a-kassa that could not answer yields no incomes, as one with nothing to report. */
	public static List<AgencyAnswer> extractAnswers(final Map<String, ?> agencyBasis) {
		if (agencyBasis == null) {
			return List.of();
		}
		return extractUnemploymentBenefitAnswers(asMap(agencyBasis.get(AGENCY_SO)));
	}

	/**
	 * An agency absent or answering with an {@code error} is unread ({@code null}), never "answered with nothing". Both
	 * paths come from the AF XSD and the LEFI schema and have not yet been seen in a real SSBTEK answer.
	 */
	public static DayCheckFacts extractDayCheckFacts(final Map<String, ?> agencyBasis) {
		if (agencyBasis == null) {
			return new DayCheckFacts(null, null, null);
		}
		final var af = toAnsweredAgency(agencyBasis.get(AGENCY_AF));
		final var fk = toAnsweredAgency(agencyBasis.get(AGENCY_FK));
		return new DayCheckFacts(extractEconomicDecisionPeriods(af), extractConsumedDays(fk), hasConsumedAllDays(fk));
	}

	private static Integer extractConsumedDays(final Map<String, Object> fk) {
		if (fk.isEmpty()) {
			return null;
		}
		return streamProgramDays(fk)
			.map(row -> toDecimal(row.get("antalForbrukade")))
			.filter(Objects::nonNull)
			.map(BigDecimal::intValue)
			.max(Integer::compare)
			.orElse(null);
	}

	private static Boolean hasConsumedAllDays(final Map<String, Object> fk) {
		if (fk.isEmpty()) {
			return null;
		}
		return streamProgramDays(fk).anyMatch(row -> "true".equalsIgnoreCase(toText(row.get("harForbrukatMaxAntal"))));
	}

	private static Stream<Map<String, Object>> streamProgramDays(final Map<String, Object> fk) {
		return asList(asMap(fk.get("formansinformation")).get("programjobdagar")).stream()
			.map(SsbtekIncomeExtractor::asMap);
	}

	private static List<DayCheckFacts.DecisionPeriod> extractEconomicDecisionPeriods(final Map<String, Object> af) {
		final var answer = asMap(af.get("Svar"));
		if (answer.isEmpty()) {
			return null;
		}
		return asList(asMap(asMap(answer.get("BeslutInfo")).get("EkonomiskaBeslut")).get("Beslut")).stream()
			.map(SsbtekIncomeExtractor::asMap)
			.map(decision -> new DayCheckFacts.DecisionPeriod(toDate(decision.get("BeslutFrom")), toDate(decision.get("BeslutTom"))))
			.filter(period -> (period.from() != null) || (period.to() != null))
			.toList();
	}

	private static Map<String, Object> toAnsweredAgency(final Object agency) {
		final var map = asMap(agency);
		if (map.containsKey("error")) {
			return Map.of();
		}
		return map;
	}

	private static List<AgencyAnswer> extractUnemploymentBenefitAnswers(final Map<String, Object> so) {
		final var answers = new ArrayList<AgencyAnswer>();
		for (final var benefitItem : asList(asMap(so.get("ArbetsloshetsersattningLista")).get("Arbetsloshetsersattning"))) {
			final var benefit = asMap(benefitItem);
			answers.add(new AgencyAnswer(
				AGENCY_SO,
				toText(benefit.get("SvarandeOrganisation")),
				toText(benefit.get("StatusSvarandeOrganisation")),
				benefit.get("AnsoktOmErsattning") != null,
				!asList(benefit.get("Utbetalningar")).isEmpty()));
		}
		return List.copyOf(answers);
	}

	private static String toDescriptionOrCode(final Object value) {
		final var map = asMap(value);
		return ofNullable(toText(map.get("beskrivning")))
			.or(() -> ofNullable(toText(map.get("kod"))))
			.orElseGet(() -> toText(map.get("id")));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asMap(final Object value) {
		if (value instanceof final Map<?, ?> map) {
			return (Map<String, Object>) map;
		}
		return Map.of();
	}

	private static List<Object> asList(final Object value) {
		if (value == null) {
			return List.of();
		}
		if (value instanceof final List<?> list) {
			return List.copyOf(list);
		}
		return List.of(value);
	}

	private static String toText(final Object value) {
		return ofNullable(value).map(Object::toString).map(String::trim).filter(text -> !text.isEmpty()).orElse(null);
	}

	private static Map<String, Object> findOnlyRow(final List<Object> details) {
		if (details.size() == 1) {
			return asMap(details.getFirst());
		}
		return Map.of();
	}

	private static BigDecimal toDecimal(final Object value) {
		return ofNullable(value).map(Object::toString).map(String::trim).map(SsbtekIncomeExtractor::parseDecimal).orElse(null);
	}

	private static BigDecimal parseDecimal(final String text) {
		try {
			return new BigDecimal(text);
		} catch (final NumberFormatException e) {
			return null;
		}
	}

	private static LocalDate toDate(final Object value) {
		return ofNullable(value).map(Object::toString).map(String::trim).map(SsbtekIncomeExtractor::parseDate).orElse(null);
	}

	/** Some SSBTEK dates carry a trailing time or offset. */
	private static LocalDate parseDate(final String text) {
		if (text.length() < 10) {
			return null;
		}
		try {
			return LocalDate.parse(text.substring(0, 10));
		} catch (final RuntimeException e) {
			return null;
		}
	}

	/** CSN's {@code "0"} means no payment date is decided yet. */
	private static LocalDate toCsnDate(final Object value) {
		final var text = toText(value);
		if ((text == null) || "0".equals(text)) {
			return null;
		}
		try {
			return LocalDate.parse(text, DateTimeFormatter.BASIC_ISO_DATE);
		} catch (final RuntimeException e) {
			return null;
		}
	}

	private static LocalDate toIsoWeekDate(final String isoYearWeek, final DayOfWeek dayOfWeek) {
		if ((isoYearWeek == null) || (isoYearWeek.length() != 6)) {
			return null;
		}
		try {
			final var year = Integer.parseInt(isoYearWeek.substring(0, 4));
			final var week = Integer.parseInt(isoYearWeek.substring(4, 6));
			return LocalDate.of(year, Month.JANUARY, 1)
				.with(IsoFields.WEEK_BASED_YEAR, year)
				.with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, week)
				.with(ChronoField.DAY_OF_WEEK, dayOfWeek.getValue());
		} catch (final RuntimeException e) {
			return null;
		}
	}
}
