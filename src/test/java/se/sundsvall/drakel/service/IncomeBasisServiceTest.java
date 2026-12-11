package se.sundsvall.drakel.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import generated.se.sundsvall.caremanagement.CalculationRequest;
import generated.se.sundsvall.caremanagement.HouseholdChild;
import generated.se.sundsvall.caremanagement.HouseholdIdentifiers;
import generated.se.sundsvall.financialaid.AgencyStatus;
import generated.se.sundsvall.financialaid.AgencyStatuses;
import generated.se.sundsvall.financialaid.FinancialAidResponse;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.financialaid.FinancialAidIntegration;
import se.sundsvall.drakel.service.incomerules.AgencyAnswer;
import se.sundsvall.drakel.service.incomerules.ApplicantRole;
import se.sundsvall.drakel.service.incomerules.ClassifiedAgencyAnswer;
import se.sundsvall.drakel.service.incomerules.ClassifiedIncome;
import se.sundsvall.drakel.service.incomerules.IncomeRulesEvaluator;
import se.sundsvall.drakel.service.incomerules.IncomeRulesResult;
import se.sundsvall.drakel.service.incomerules.SsbtekIncome;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.configuration.ClockConfiguration.SWEDISH_TIME;

@ExtendWith(MockitoExtension.class)
class IncomeBasisServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "3ddab9bd-2913-479c-bcba-2bdedc372d0b";
	private static final String APPLICANT_PARTY_ID = "cbfdcea3-72d9-40ee-ad9c-4472b6b37bd1";
	private static final String APPLICANT_PNR = "199001011234";
	private static final String CO_APPLICANT_PNR = "198505050505";
	private static final String CHILD_PNR = "201001010003";
	private static final YearMonth JUNE = YearMonth.of(2026, 6);
	private static final YearMonth OCTOBER = YearMonth.of(2026, 10);

	@Mock
	private CareManagementIntegration careManagementIntegrationMock;

	@Mock
	private FinancialAidIntegration financialAidIntegrationMock;

	@Mock
	private IncomeRulesEvaluator incomeRulesEvaluatorMock;

	@Captor
	private ArgumentCaptor<List<SsbtekIncome>> incomesCaptor;

	private IncomeBasisService incomeBasisService;

	@BeforeEach
	void setUp() {
		incomeBasisService = createIncomeBasisService(LocalDate.of(2026, 11, 15));
	}

	private IncomeBasisService createIncomeBasisService(final LocalDate today) {
		return new IncomeBasisService(careManagementIntegrationMock, financialAidIntegrationMock, incomeRulesEvaluatorMock, JsonMapper.builder().build(),
			Clock.fixed(today.atStartOfDay(SWEDISH_TIME).toInstant(), SWEDISH_TIME));
	}

	private boolean prepareJune(final boolean lastAttempt) {
		return incomeBasisService.prepareIncomeBasis(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT_PARTY_ID, null, JUNE, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30), lastAttempt);
	}

	private boolean prepareJuneWithCoApplicant() {
		return incomeBasisService.prepareIncomeBasis(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT_PARTY_ID, "co-party-id", JUNE, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30), false);
	}

	private boolean prepareOctober() {
		return incomeBasisService.prepareIncomeBasis(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT_PARTY_ID, null, OCTOBER, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 10, 31), false);
	}

	private void mockHousehold(final String applicantPnr, final String coApplicantPnr, final HouseholdChild... children) {
		when(careManagementIntegrationMock.getHouseholdIdentifiers(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.thenReturn(new HouseholdIdentifiers().errandNumber("EB-26060001").applicantPersonId(applicantPnr).coApplicantPersonId(coApplicantPnr).children(List.of(children)));
	}

	private void mockBasisInJune(final String personalNumber, final FinancialAidResponse basis) {
		when(financialAidIntegrationMock.getFinancialAidBasis(MUNICIPALITY_ID, personalNumber, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30))).thenReturn(basis);
	}

	private void mockNoRulesFiring() {
		when(incomeRulesEvaluatorMock.evaluate(any(), any(), any())).thenReturn(new IncomeRulesResult(List.of(), List.of()));
	}

	private static FinancialAidResponse createEmptyFkBasis() {
		return new FinancialAidResponse().fk(Map.of("utlamnare", List.of()));
	}

	private static FinancialAidResponse createAgencyError() {
		return new FinancialAidResponse().fk(Map.of())
			.status(new AgencyStatuses().fk(new AgencyStatus().result(AgencyStatus.ResultEnum.ERROR).errorSource(AgencyStatus.ErrorSourceEnum.BT).errorCode("403")));
	}

	private CalculationRequest captureRequest() {
		final var captor = ArgumentCaptor.forClass(CalculationRequest.class);
		verify(careManagementIntegrationMock).prepareCalculation(eq(MUNICIPALITY_ID), eq(NAMESPACE), captor.capture());
		return captor.getValue();
	}

	@Test
	void postsTheClassifiedIncomesOfTheHousehold() {
		mockHousehold(APPLICANT_PNR, CO_APPLICANT_PNR);
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		mockBasisInJune(CO_APPLICANT_PNR, createEmptyFkBasis());
		when(incomeRulesEvaluatorMock.evaluate(any(), any(), any())).thenReturn(new IncomeRulesResult(
			List.of(new ClassifiedIncome(new SsbtekIncome("Bostadsbidrag", null, null, BigDecimal.valueOf(4500), null, null, null, null, null), "TA_MED", "Bostadsbidrag", false, "Ta med"))));

		assertThat(incomeBasisService.prepareIncomeBasis(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT_PARTY_ID, "co-party-id", JUNE, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30), false))
			.isFalse();

		final var request = captureRequest();
		assertThat(request.getErrandId()).isEqualTo(ERRAND_ID);
		assertThat(request.getApplicant()).isEqualTo(APPLICANT_PARTY_ID);
		assertThat(request.getCoApplicant()).isEqualTo("co-party-id");
		assertThat(request.getApplicationMonth()).isEqualTo("2026-06");
		assertThat(request.getSsbtekError()).isFalse();
		assertThat(request.getClassifiedIncomes()).isEqualTo("""
			[{"income":{"forman":"Bostadsbidrag","delforman":null,"beloppstyp":null,"netAmount":4500,"period":null,"periodFran":null,"periodTill":null,"dagar":null,\
			"role":null,"partyId":null},"atgard":"TA_MED","normberakning":"Bostadsbidrag","varning":false,"regel":"Ta med","jamforelseperiod":false}]""");
		assertThat(request.getChangeWarnings()).isEmpty();
	}

	/**
	 * The day check reads the applicant's basis only: the co-applicant's AF decision is not taken, and the applicant's
	 * unread AF stays unread rather than "no decision".
	 */
	@Test
	void takesTheDayCheckBasisFromTheApplicantOnly() {
		mockHousehold(APPLICANT_PNR, CO_APPLICANT_PNR);
		mockBasisInJune(APPLICANT_PNR, new FinancialAidResponse().fk(
			Map.of("formansinformation", Map.of("programjobdagar", List.of(Map.of("antalForbrukade", 212, "harForbrukatMaxAntal", false))))));
		mockBasisInJune(CO_APPLICANT_PNR, new FinancialAidResponse().af(
			Map.of("Svar", Map.of("BeslutInfo", Map.of("EkonomiskaBeslut", Map.of("Beslut", Map.of("BeslutFrom", "2026-05-01")))))));
		mockNoRulesFiring();

		prepareJuneWithCoApplicant();

		final var dayCheckBasis = captureRequest().getDayCheckBasis();
		assertThat(dayCheckBasis.getEconomicDecisionPeriods()).isNull();
		assertThat(dayCheckBasis.getConsumedDays()).isEqualTo(212);
		assertThat(dayCheckBasis.getAllDaysConsumed()).isFalse();
	}

	/** A household without a co-applicant has nobody to read SSBTEK for in that column. */
	@ParameterizedTest
	@NullAndEmptySource
	void readsNoBasisForACoApplicantTheHouseholdDoesNotHave(final String coApplicantPnr) {
		mockHousehold(APPLICANT_PNR, coApplicantPnr);
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		mockNoRulesFiring();

		prepareJune(false);

		verify(financialAidIntegrationMock).getFinancialAidBasis(MUNICIPALITY_ID, APPLICANT_PNR, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30));
		verifyNoMoreInteractions(financialAidIntegrationMock);
		assertThat(captureRequest().getUnhandledIncomes()).isEmpty();
	}

	/**
	 * The process names a co-applicant care-management has no personal number for, so the caseworker must check by hand.
	 */
	@ParameterizedTest
	@NullAndEmptySource
	void listsACoApplicantWithoutAPersonalNumberAsUnread(final String coApplicantPnr) {
		mockHousehold(APPLICANT_PNR, coApplicantPnr);
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		mockNoRulesFiring();

		prepareJuneWithCoApplicant();

		verify(financialAidIntegrationMock).getFinancialAidBasis(MUNICIPALITY_ID, APPLICANT_PNR, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30));
		verifyNoMoreInteractions(financialAidIntegrationMock);
		final var request = captureRequest();
		assertThat(request.getUnhandledIncomes()).containsExactly("Medsökandens inkomster kunde inte läsas: personnummer saknas");
		assertThat(request.getCoApplicant()).isEqualTo("co-party-id");
	}

	/** The calculation has no column for a co-applicant the process does not name, so care-management's is not read. */
	@Test
	void readsNoBasisForACoApplicantTheProcessDoesNotName() {
		mockHousehold(APPLICANT_PNR, CO_APPLICANT_PNR);
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		mockNoRulesFiring();

		prepareJune(false);

		verify(financialAidIntegrationMock, never()).getFinancialAidBasis(eq(MUNICIPALITY_ID), eq(CO_APPLICANT_PNR), any(), any());
		final var request = captureRequest();
		assertThat(request.getCoApplicant()).isNull();
		assertThat(request.getUnhandledIncomes()).isEmpty();
	}

	@Test
	void sendsTheApplicantsEconomicDecisionPeriods() {
		mockHousehold(APPLICANT_PNR, null);
		mockBasisInJune(APPLICANT_PNR, new FinancialAidResponse().af(
			Map.of("Svar", Map.of("BeslutInfo", Map.of("EkonomiskaBeslut", Map.of("Beslut", Map.of("BeslutFrom", "2026-05-01", "BeslutTom", "2026-06-30")))))));
		mockNoRulesFiring();

		prepareJune(false);

		final var dayCheckBasis = captureRequest().getDayCheckBasis();
		assertThat(dayCheckBasis.getEconomicDecisionPeriods()).singleElement().satisfies(period -> {
			assertThat(period.getFromDate()).isEqualTo(LocalDate.of(2026, 5, 1));
			assertThat(period.getToDate()).isEqualTo(LocalDate.of(2026, 6, 30));
		});
		assertThat(dayCheckBasis.getConsumedDays()).isNull();
		assertThat(dayCheckBasis.getAllDaysConsumed()).isNull();
	}

	/**
	 * Running the rules over a basis we know we could not read would report an income we never saw as one the applicant
	 * lacks.
	 */
	@Test
	void skipsTheRulesAndReportsAReadFailureWhenAnAgencyCouldNotAnswer() {
		mockHousehold(APPLICANT_PNR, null);
		mockBasisInJune(APPLICANT_PNR, createAgencyError());

		assertThat(prepareJune(false)).isTrue();

		final var request = captureRequest();
		assertThat(request.getSsbtekError()).isTrue();
		assertThat(request.getClassifiedIncomes()).isEqualTo("");
		assertThat(request.getChangeWarnings()).isEmpty();
		verifyNoInteractions(incomeRulesEvaluatorMock);
	}

	/** The log names the agency and its error code, which is how the codes seen in production become known. */
	@Test
	void logsWhichAgencyCouldNotAnswerWithoutThePersonalNumber() {
		final var logAppender = new ListAppender<ILoggingEvent>();
		logAppender.start();
		final var logger = (Logger) LoggerFactory.getLogger(IncomeBasisService.class);
		logger.addAppender(logAppender);
		mockHousehold(APPLICANT_PNR, null);
		mockBasisInJune(APPLICANT_PNR, createAgencyError());

		try {
			prepareJune(false);
		} finally {
			logger.detachAppender(logAppender);
		}

		assertThat(logAppender.list).extracting(ILoggingEvent::getFormattedMessage)
			.anySatisfy(message -> assertThat(message).contains("fk ERROR BT/403"))
			.allSatisfy(message -> assertThat(message).doesNotContain(APPLICANT_PNR));
	}

	/** A downstream blip rides the retries rather than degrading a recoverable outage into a warning. */
	@Test
	void rethrowsWhenTheReadFailsAndRetriesRemain() {
		mockHousehold(APPLICANT_PNR, null);
		when(financialAidIntegrationMock.getFinancialAidBasis(any(), any(), any(), any())).thenThrow(new IllegalStateException("gateway down"));

		assertThatThrownBy(() -> prepareJune(false)).isInstanceOf(IllegalStateException.class).hasMessage("gateway down");

		verify(careManagementIntegrationMock, never()).prepareCalculation(any(), any(), any());
	}

	@Test
	void reportsAReadFailureWhenTheReadFailsOnTheLastAttempt() {
		mockHousehold(APPLICANT_PNR, null);
		when(financialAidIntegrationMock.getFinancialAidBasis(any(), any(), any(), any())).thenThrow(new IllegalStateException("gateway down"));

		assertThat(prepareJune(true)).isTrue();
		assertThat(captureRequest().getSsbtekError()).isTrue();
	}

	/** A client's message holds the URL it called, and the URL holds the personal number. */
	@Test
	void logsAFailedReadWithoutThePersonalNumber() {
		final var logAppender = new ListAppender<ILoggingEvent>();
		logAppender.start();
		final var logger = (Logger) LoggerFactory.getLogger(IncomeBasisService.class);
		logger.addAppender(logAppender);
		mockHousehold(APPLICANT_PNR, null);
		when(financialAidIntegrationMock.getFinancialAidBasis(any(), any(), any(), any()))
			.thenThrow(new IllegalStateException("GET /2281/financial-aid?personalNumber=%s failed".formatted(APPLICANT_PNR)));

		try {
			prepareJune(true);
		} finally {
			logger.detachAppender(logAppender);
		}

		assertThat(logAppender.list).isNotEmpty().allSatisfy(event -> {
			assertThat(event.getFormattedMessage()).doesNotContain(APPLICANT_PNR);
			assertThat(event.getThrowableProxy()).isNull();
		});
	}

	/** A refused request is this service's fault, so it raises an incident rather than reading as a read failure. */
	@Test
	void letsAFailureNoRetryCanFixThroughOnTheLastAttempt() {
		mockHousehold(APPLICANT_PNR, null);
		when(financialAidIntegrationMock.getFinancialAidBasis(any(), any(), any(), any())).thenThrow(new NonRetryableException("Financial aid refused the SSBTEK read"));

		assertThatThrownBy(() -> prepareJune(true)).isInstanceOf(NonRetryableException.class);

		verify(careManagementIntegrationMock, never()).prepareCalculation(any(), any(), any());
	}

	/**
	 * An applicant we cannot name was never asked: reporting a read failure would blame SSBTEK for a fault on the errand.
	 */
	@Test
	void failsRatherThanDegradingWhenTheApplicantHasNoPersonalNumber() {
		mockHousehold(null, null);

		assertThatThrownBy(() -> prepareJune(true))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageContaining("No personal number could be resolved for the applicant")
			.hasMessageContaining(ERRAND_ID);

		verifyNoInteractions(financialAidIntegrationMock, incomeRulesEvaluatorMock);
	}

	/** Eleven months a year the rule cannot fire, and an extra disclosure to ask it anyway is not worth paying. */
	@Test
	void doesNotReadTheWiderWindowOutsideOctober() {
		mockHousehold(APPLICANT_PNR, null);
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		mockNoRulesFiring();

		prepareJune(false);

		verify(financialAidIntegrationMock).getFinancialAidBasis(MUNICIPALITY_ID, APPLICANT_PNR, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30));
		verify(financialAidIntegrationMock, never()).getFinancialAidBasis(eq(MUNICIPALITY_ID), eq(APPLICANT_PNR), eq(LocalDate.of(2026, 6, 1)), any());
	}

	/** October's one read is the main read, so a failure rides the retries rather than dropping the warning. */
	@Test
	void rethrowsWhenTheOctoberReadFailsAndRetriesRemain() {
		mockHousehold(APPLICANT_PNR, null);
		when(financialAidIntegrationMock.getFinancialAidBasis(MUNICIPALITY_ID, APPLICANT_PNR, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 10, 31))).thenThrow(new IllegalStateException("gateway down"));

		assertThatThrownBy(this::prepareOctober).isInstanceOf(IllegalStateException.class);

		verify(careManagementIntegrationMock, never()).prepareCalculation(any(), any(), any());
	}

	/** financial-aid refuses an end in the future, so a read during October ends today. */
	@Test
	void endsTheOctoberReadTodayWhileOctoberIsRunning() {
		incomeBasisService = createIncomeBasisService(LocalDate.of(2026, 10, 12));
		mockHousehold(APPLICANT_PNR, null);
		when(financialAidIntegrationMock.getFinancialAidBasis(MUNICIPALITY_ID, APPLICANT_PNR, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 10, 12))).thenReturn(createEmptyFkBasis());
		mockNoRulesFiring();

		incomeBasisService.prepareIncomeBasis(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT_PARTY_ID, null, OCTOBER, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 10, 12), false);

		verify(financialAidIntegrationMock).getFinancialAidBasis(MUNICIPALITY_ID, APPLICANT_PNR, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 10, 12));
	}

	/** Phrased as a statement about our check, never about the applicant, and never read as "this person has nothing". */
	@Test
	void surfacesAnUnverifiableAgencyAnswerAsUnhandled() {
		mockHousehold(APPLICANT_PNR, null);
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		when(incomeRulesEvaluatorMock.evaluate(any(), any(), any())).thenReturn(new IncomeRulesResult(List.of(), List.of(
			new ClassifiedAgencyAnswer(new AgencyAnswer("so", "Unionens a-kassa", "okänd", false, false), "EJ_KONTROLLERBAR", "Kunde inte tolkas"),
			new ClassifiedAgencyAnswer(new AgencyAnswer("so", null, "okänd", false, false), "EJ_KONTROLLERBAR", null),
			new ClassifiedAgencyAnswer(new AgencyAnswer("so", "Svarande", "ok", true, true), "SVARAT", null))));

		prepareJune(false);

		assertThat(captureRequest().getUnhandledIncomes()).containsExactlyInAnyOrder(
			"A-kassa Unionens a-kassa: kunde inte kontrolleras – Kunde inte tolkas",
			"A-kassa (okänd organisation): kunde inte kontrolleras");
	}

	@Test
	void listsAFlaggedOrOffListIncomeAsUnhandled() {
		mockHousehold(APPLICANT_PNR, null);
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		when(incomeRulesEvaluatorMock.evaluate(any(), any(), any())).thenReturn(new IncomeRulesResult(List.of(
			new ClassifiedIncome(createIncome("Barnbidrag"), "TA_MED", "Barnbidrag", true, null),
			new ClassifiedIncome(createIncome("Okänd förmån"), "EJ_PA_LISTAN", null, false, null),
			new ClassifiedIncome(createIncome("Bostadsbidrag"), "TA_MED", "Bostadsbidrag", false, "Ta med")), List.of()));

		prepareJune(false);

		assertThat(captureRequest().getUnhandledIncomes()).containsExactly("Barnbidrag (TA_MED)", "Okänd förmån (EJ_PA_LISTAN)");
	}

	/** The applicant and the child read the same rule, and the caseworker needs the warning once. */
	@Test
	void addsTheStudiehjalpWarningToTheChangeWarningsOnce() {
		mockHousehold(APPLICANT_PNR, null, new HouseholdChild().partyId("child-1").personId(CHILD_PNR));
		when(financialAidIntegrationMock.getFinancialAidBasis(MUNICIPALITY_ID, APPLICANT_PNR, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 10, 31))).thenReturn(createStudiehjalpPaidInJune());
		when(financialAidIntegrationMock.getFinancialAidBasis(MUNICIPALITY_ID, CHILD_PNR, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 10, 31))).thenReturn(createStudiehjalpPaidInJune());
		when(incomeRulesEvaluatorMock.evaluate(any(), any(), any())).thenReturn(new IncomeRulesResult(List.of()));

		prepareOctober();

		assertThat(captureRequest().getChangeWarnings()).containsExactly(
			"Studiehjälp utbetalades i juni men utbetalning saknas i september – kontrollera om ungdom ska ha studiehjälp");
	}

	/** October reads from June for the seasonal rule, but the income rules see only the process's window. */
	@Test
	void runsTheRulesOverTheProcessWindowOnlyInOctober() {
		mockHousehold(APPLICANT_PNR, null);
		when(financialAidIntegrationMock.getFinancialAidBasis(MUNICIPALITY_ID, APPLICANT_PNR, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 10, 31))).thenReturn(new FinancialAidResponse().csn(
			Map.of("Personer", Map.of("Person", Map.of("Studiehjalp", Map.of("Arenden", Map.of("Arende", Map.of(
				"UtbetalningsPlan", Map.of("Utbetalning", List.of(
					Map.of("utbetdatum", "20260625", "totbelopp", "1250"),
					Map.of("utbetdatum", "20260825", "totbelopp", "1250")))))))))));
		mockNoRulesFiring();

		prepareOctober();

		verify(incomeRulesEvaluatorMock).evaluate(incomesCaptor.capture(), any(), any());
		assertThat(incomesCaptor.getValue()).singleElement()
			.satisfies(income -> assertThat(income.getAttributionDate()).isEqualTo(LocalDate.of(2026, 8, 25)));
	}

	private static SsbtekIncome createIncome(final String benefit) {
		return new SsbtekIncome(benefit, null, null, BigDecimal.valueOf(1250), null, ApplicantRole.APPLICANT);
	}

	private static FinancialAidResponse createStudiehjalpPaidInJune() {
		return new FinancialAidResponse().csn(Map.of("Personer", Map.of("Person", Map.of("Studiehjalp", Map.of("Arenden", Map.of("Arende", Map.of(
			"UtbetalningsPlan", Map.of("Utbetalning", Map.of("utbetdatum", "20260625", "totbelopp", "1250")))))))));
	}

	private static FinancialAidResponse createChildPension() {
		return new FinancialAidResponse().fk(Map.of("formansinformation", Map.of("utbetalningsuppgift", List.of(Map.of(
			"nettobelopp", Map.of("summa", 1200),
			"formansfamilj", Map.of("beskrivning", "Barnpension"),
			"datum", "2026-06-25")))));
	}

	/** A child's incomes go through the same rules as the adults', tagged with the child. */
	@Test
	void tagsAChildsIncomesWithTheChildsPartyId() {
		mockHousehold(APPLICANT_PNR, null, new HouseholdChild().partyId("child-1").personId(CHILD_PNR));
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		mockBasisInJune(CHILD_PNR, createChildPension());
		mockNoRulesFiring();

		prepareJune(false);

		verify(incomeRulesEvaluatorMock).evaluate(incomesCaptor.capture(), any(), any());
		assertThat(incomesCaptor.getValue()).singleElement().satisfies(income -> {
			assertThat(income.benefit()).isEqualTo("Barnpension");
			assertThat(income.role()).isEqualTo(ApplicantRole.CHILD);
			assertThat(income.partyId()).isEqualTo("child-1");
		});
	}

	@Test
	void reportsAChildWithoutAPersonalNumberAsUnread() {
		mockHousehold(APPLICANT_PNR, null, new HouseholdChild().partyId("child-2"));
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		mockNoRulesFiring();

		prepareJune(false);

		assertThat(captureRequest().getUnhandledIncomes()).containsExactly(IncomeBasisService.UNREADABLE_CHILDREN_TEXT.formatted(1));
	}

	/** A child without a party id cannot be placed in the calculation, so it is neither read nor reported. */
	@Test
	void leavesOutAChildWithoutAPartyId() {
		mockHousehold(APPLICANT_PNR, null, new HouseholdChild().personId("201202020004"));
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		mockNoRulesFiring();

		prepareJune(false);

		verify(financialAidIntegrationMock, never()).getFinancialAidBasis(eq(MUNICIPALITY_ID), eq("201202020004"), any(), any());
		assertThat(captureRequest().getUnhandledIncomes()).isEmpty();
	}

	@Test
	void reportsAReadFailureWhenAChildsAgencyCouldNotAnswer() {
		mockHousehold(APPLICANT_PNR, null, new HouseholdChild().partyId("child-1").personId(CHILD_PNR));
		mockBasisInJune(APPLICANT_PNR, createEmptyFkBasis());
		mockBasisInJune(CHILD_PNR, createAgencyError());

		assertThat(prepareJune(false)).isTrue();
		assertThat(captureRequest().getSsbtekError()).isTrue();
		verifyNoInteractions(incomeRulesEvaluatorMock);
	}

	/** Studiehjälp is a youth's income, so the seasonal rule reads each child's wider window too. */
	@Test
	void readsTheWiderStudiehjalpWindowForEachChildInOctober() {
		mockHousehold(APPLICANT_PNR, null, new HouseholdChild().partyId("child-1").personId(CHILD_PNR));
		when(financialAidIntegrationMock.getFinancialAidBasis(eq(MUNICIPALITY_ID), any(), any(), any())).thenReturn(createEmptyFkBasis());
		mockNoRulesFiring();

		prepareOctober();

		verify(financialAidIntegrationMock).getFinancialAidBasis(MUNICIPALITY_ID, APPLICANT_PNR, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 10, 31));
		verify(financialAidIntegrationMock).getFinancialAidBasis(MUNICIPALITY_ID, CHILD_PNR, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 10, 31));
		verifyNoMoreInteractions(financialAidIntegrationMock);
	}
}
