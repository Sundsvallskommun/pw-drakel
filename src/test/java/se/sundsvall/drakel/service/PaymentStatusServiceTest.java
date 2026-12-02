package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.FinancialAssistanceData;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.lifecareintegrator.ActualisationProposal;
import generated.se.sundsvall.lifecareintegrator.ActualisationType;
import generated.se.sundsvall.lifecareintegrator.Lookup;
import generated.se.sundsvall.lifecareintegrator.Payment;
import generated.se.sundsvall.lifecareintegrator.ProposalCase;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.exception.ServerProblem;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.lifecareintegrator.LifecareIntegratorIntegration;
import se.sundsvall.drakel.service.model.PaymentStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static se.sundsvall.drakel.configuration.ClockConfiguration.SWEDISH_TIME;

@ExtendWith(MockitoExtension.class)
class PaymentStatusServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "errand-id";
	private static final String APPLICANT = "party-id";
	private static final YearMonth APPLICATION_MONTH = YearMonth.of(2026, 11);
	private static final Integer SERVICE_ID = 7700;
	private static final String TYPE = "Ek Återansökan Digital Ekonomiskt bistånd";
	// Tuesday 10 November 2026; the window runs from the month before to a month past today.
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-10T10:00:00Z"), SWEDISH_TIME);
	private static final LocalDate WINDOW_FROM = LocalDate.of(2026, 10, 1);
	private static final LocalDate WINDOW_TO = LocalDate.of(2026, 12, 10);
	// Monday 2 November: the deadline is Thursday 5 November, so 10 November is overdue.
	private static final Decision OVERDUE_DECISION = new Decision().decisionType("PAYMENT").decisionDate(LocalDate.of(2026, 11, 2));

	@Mock
	private CareManagementIntegration careManagementIntegrationMock;

	@Mock
	private LifecareIntegratorIntegration lifecareIntegratorIntegrationMock;

	private PaymentStatusService paymentStatusService;

	@BeforeEach
	void setUp() {
		final var properties = new ActualisationProperties(TYPE, "EK Nyansökan Digital Ekonomiskt bistånd", "Den enskilde", "Ekonomiskt bistånd", "Ekonomiskt bistånd", 36, 1000);
		paymentStatusService = new PaymentStatusService(careManagementIntegrationMock, lifecareIntegratorIntegrationMock, properties, CLOCK);
	}

	@Test
	void linkedPaymentsThatAreAllPaidAreEffectuated() {
		mockErrand(errandWithLinkedPayments(List.of("1", "2")));
		mockDecisions(List.of(OVERDUE_DECISION));
		mockPayments(List.of(paid(1, SERVICE_ID, "2026-11"), paid(2, SERVICE_ID, "2026-11")));

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(true, "", false));
		verify(lifecareIntegratorIntegrationMock).getPayments(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, WINDOW_FROM, WINDOW_TO);
		verify(careManagementIntegrationMock, never()).linkLifecarePayments(any(), any(), any(), any());
	}

	@Test
	void linkedPaymentsOfWhichOneIsUnpaidAreNotEffectuatedAndOverdueAfterTheDeadline() {
		mockErrand(errandWithLinkedPayments(List.of("1", "2")));
		mockDecisions(List.of(OVERDUE_DECISION));
		mockPayments(List.of(paid(1, SERVICE_ID, "2026-11"), unpaid(2, SERVICE_ID, "2026-11")));

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "1 av 2 kopplade utbetalningar är inte utbetalda i Lifecare ännu", true));
	}

	@Test
	void noPaymentOnTheServiceForTheMonthIsNotEffectuated() {
		mockErrand(errandWithService());
		mockDecisions(List.of(OVERDUE_DECISION));
		mockPayments(List.of(paid(1, 9999, "2026-11"), paid(2, SERVICE_ID, "2026-10"), new Payment().serviceId(SERVICE_ID).concernedMonth("2026-11")));

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "Ingen utbetalning för 2026-11 hittas på ärendets insats i Lifecare ännu", true));
		verify(careManagementIntegrationMock, never()).linkLifecarePayments(any(), any(), any(), any());
	}

	@Test
	void paymentsOnTheServiceOfWhichOneIsUnpaidAreNotEffectuated() {
		mockErrand(errandWithService());
		mockDecisions(List.of());
		mockPayments(List.of(paid(1, SERVICE_ID, "2026-11"), unpaid(2, SERVICE_ID, "Nov 2026-11")));
		mockClaims(List.of("1", "2"), List.of());

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "1 av 2 utbetalningar på ärendets insats är inte utbetalda i Lifecare ännu", false));
		verify(careManagementIntegrationMock, never()).linkLifecarePayments(any(), any(), any(), any());
	}

	@Test
	void paymentsOnTheServiceThatAreAllPaidAreLinkedInOneCallAndEffectuated() {
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.thenReturn(errandWithService(), errandWithLinkedPayments(List.of("1", "2")));
		mockDecisions(List.of(OVERDUE_DECISION));
		mockPayments(List.of(paid(1, SERVICE_ID, "2026-11"), paid(2, SERVICE_ID, "2026-11"), paid(2, SERVICE_ID, "2026-11")));
		mockClaims(List.of("1", "2"), List.of());

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(true, "", false));
		verify(careManagementIntegrationMock).linkLifecarePayments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, List.of("1", "2"));
	}

	/** An unpaid payment another errand holds is left out before counting, so it does not hold this errand back. */
	@Test
	void paymentsAnotherErrandHoldsAreLeftOutBeforeTheUnpaidAreCounted() {
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.thenReturn(errandWithService(), errandWithLinkedPayments(List.of("1")));
		mockDecisions(List.of(OVERDUE_DECISION));
		mockPayments(List.of(paid(1, SERVICE_ID, "2026-11"), unpaid(2, SERVICE_ID, "2026-11")));
		mockClaims(List.of("1", "2"), List.of("2"));

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(true, "", false));
		verify(careManagementIntegrationMock).linkLifecarePayments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, List.of("1"));
	}

	@Test
	void paymentsAllHeldByAnotherErrandAreNoPaymentOfThisOne() {
		mockErrand(errandWithService());
		mockDecisions(List.of(OVERDUE_DECISION));
		mockPayments(List.of(paid(1, SERVICE_ID, "2026-11")));
		mockClaims(List.of("1"), List.of("1"));

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "Ingen utbetalning för 2026-11 hittas på ärendets insats i Lifecare ännu", true));
		verify(careManagementIntegrationMock, never()).linkLifecarePayments(any(), any(), any(), any());
	}

	/** A caseworker linked an unpaid payment while the step ran, and the errand is paid only when that one is too. */
	@Test
	void aPaymentLinkedMeanwhileMustBePaidAsWell() {
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.thenReturn(errandWithService(), errandWithLinkedPayments(List.of("1", "3")));
		mockDecisions(List.of(OVERDUE_DECISION));
		mockPayments(List.of(paid(1, SERVICE_ID, "2026-11"), unpaid(3, SERVICE_ID, "2026-12")));
		mockClaims(List.of("1"), List.of());

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "1 av 2 kopplade utbetalningar är inte utbetalda i Lifecare ännu", true));
	}

	@Test
	void aServiceIdFoundInLifecareIsSetOnTheErrand() {
		mockErrand(new FinancialAssistanceView());
		mockDecisions(List.of(OVERDUE_DECISION));
		when(lifecareIntegratorIntegrationMock.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, APPLICANT)).thenReturn(proposalWithService());
		mockPayments(List.of());

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "Ingen utbetalning för 2026-11 hittas på ärendets insats i Lifecare ännu", true));
		verify(careManagementIntegrationMock).linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, SERVICE_ID);
	}

	@Test
	void anApplicantWithoutAServiceCannotBeChecked() {
		mockErrand(new FinancialAssistanceView());
		mockDecisions(List.of(OVERDUE_DECISION));
		when(lifecareIntegratorIntegrationMock.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, APPLICANT)).thenReturn(new ActualisationProposal());

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "Ärendets insats i Lifecare är okänd – utbetalningen kan inte kontrolleras", true));
		verify(careManagementIntegrationMock, never()).linkLifecareService(any(), any(), any(), any());
		verifyNoMoreInteractions(lifecareIntegratorIntegrationMock);
	}

	/** Setting the service on the errand is no lookup: care-management refusing it raises the incident. */
	@Test
	void aRefusedServiceLinkIsNotSwallowed() {
		mockErrand(new FinancialAssistanceView());
		mockDecisions(List.of(OVERDUE_DECISION));
		when(lifecareIntegratorIntegrationMock.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, APPLICANT)).thenReturn(proposalWithService());
		final var refusal = new NonRetryableException("Care management refused the Lifecare service");
		doThrow(refusal).when(careManagementIntegrationMock).linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, SERVICE_ID);

		assertThatThrownBy(this::checkPaymentStatus).isSameAs(refusal);
	}

	/** The lookup is best effort: the next run tries again. */
	@Test
	void aFailedServiceLookupCannotBeChecked() {
		mockErrand(new FinancialAssistanceView());
		mockDecisions(List.of());
		when(lifecareIntegratorIntegrationMock.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, APPLICANT)).thenThrow(new ServerProblem(BAD_GATEWAY, "down"));

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "Ärendets insats i Lifecare är okänd – utbetalningen kan inte kontrolleras", false));
		verifyNoMoreInteractions(lifecareIntegratorIntegrationMock);
	}

	/** The earliest payment decision counts, by its decision date or else the Swedish day it was recorded. */
	@Test
	void theDeadlineCountsFromTheEarliestPaymentDecision() {
		mockErrand(errandWithLinkedPayments(List.of("1")));
		mockDecisions(List.of(
			new Decision().decisionType("RECOMMENDATION").decisionDate(LocalDate.of(2026, 10, 1)),
			new Decision().decisionType("PAYMENT").decisionDate(LocalDate.of(2026, 11, 9)),
			new Decision().decisionType("PAYMENT").created(OffsetDateTime.of(2026, 11, 4, 23, 30, 0, 0, ZoneOffset.UTC)),
			new Decision().decisionType("PAYMENT")));
		mockPayments(List.of(unpaid(1, SERVICE_ID, "2026-11")));

		// Recorded on 5 November Swedish time: the deadline is Tuesday 10 November, today, so not overdue yet.
		assertThat(checkPaymentStatus().overdue()).isFalse();
	}

	@Test
	void noPaymentDecisionGivesTheDeadlineFromToday() {
		mockErrand(errandWithLinkedPayments(List.of("1")));
		mockDecisions(List.of());
		mockPayments(List.of());

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "1 av 1 kopplade utbetalningar är inte utbetalda i Lifecare ännu", false));
	}

	private PaymentStatus checkPaymentStatus() {
		return paymentStatusService.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT, APPLICATION_MONTH);
	}

	private void mockErrand(final FinancialAssistanceView errand) {
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand);
	}

	private void mockDecisions(final List<Decision> decisions) {
		when(careManagementIntegrationMock.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(decisions);
	}

	private void mockClaims(final List<String> paymentIds, final List<String> claimedElsewhere) {
		when(careManagementIntegrationMock.getLifecarePaymentsClaimedElsewhere(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, paymentIds)).thenReturn(claimedElsewhere);
	}

	private void mockPayments(final List<Payment> payments) {
		when(lifecareIntegratorIntegrationMock.getPayments(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, WINDOW_FROM, WINDOW_TO)).thenReturn(payments);
	}

	private static FinancialAssistanceView errandWithService() {
		return new FinancialAssistanceView().lifecareServiceId(SERVICE_ID).data(new FinancialAssistanceData());
	}

	private static FinancialAssistanceView errandWithLinkedPayments(final List<String> paymentIds) {
		return new FinancialAssistanceView().lifecareServiceId(SERVICE_ID).data(new FinancialAssistanceData().lifecarePaymentIds(paymentIds));
	}

	private static ActualisationProposal proposalWithService() {
		return new ActualisationProposal()
			.actualisationTypes(List.of(new ActualisationType().id(1).name(TYPE).serviceTypes(List.of(new Lookup().id(27)))))
			.services(List.of(new ProposalCase().id(1234).type(99), new ProposalCase().id(SERVICE_ID).type(27)));
	}

	private static Payment paid(final int id, final Integer serviceId, final String concernedMonth) {
		return new Payment().id(id).serviceId(serviceId).concernedMonth(concernedMonth).payDate(LocalDate.of(2026, 11, 3));
	}

	private static Payment unpaid(final int id, final Integer serviceId, final String concernedMonth) {
		return new Payment().id(id).serviceId(serviceId).concernedMonth(concernedMonth);
	}
}
