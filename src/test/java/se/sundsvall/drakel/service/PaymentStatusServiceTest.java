package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.FinancialAssistanceData;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.lifecareintegrator.Payment;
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
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.lifecareintegrator.LifecareIntegratorIntegration;
import se.sundsvall.drakel.service.model.PaymentStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.configuration.ClockConfiguration.SWEDISH_TIME;

@ExtendWith(MockitoExtension.class)
class PaymentStatusServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "errand-id";
	private static final String APPLICANT = "party-id";
	private static final YearMonth APPLICATION_MONTH = YearMonth.of(2026, 11);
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
		paymentStatusService = new PaymentStatusService(careManagementIntegrationMock, lifecareIntegratorIntegrationMock, CLOCK);
	}

	@Test
	void linkedPaymentsThatAreAllPaidAreEffectuated() {
		mockErrand(errandWithLinkedPayments(List.of("1", "2")));
		mockDecisions(List.of(OVERDUE_DECISION));
		mockPayments(List.of(paid(1), paid(2), paid(2), new Payment().payDate(LocalDate.of(2026, 11, 3))));

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(true, "", false));
		verify(lifecareIntegratorIntegrationMock).getPayments(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, WINDOW_FROM, WINDOW_TO);
	}

	@Test
	void linkedPaymentsOfWhichOneIsUnpaidAreNotEffectuatedAndOverdueAfterTheDeadline() {
		mockErrand(errandWithLinkedPayments(List.of("1", "2")));
		mockDecisions(List.of(OVERDUE_DECISION));
		mockPayments(List.of(paid(1), unpaid(2)));

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "1 av 2 kopplade utbetalningar är inte utbetalda i Lifecare ännu", true));
	}

	@Test
	void noLinkedPaymentIsNotEffectuatedWithoutAskingLifecare() {
		mockErrand(new FinancialAssistanceView());
		mockDecisions(List.of(OVERDUE_DECISION));

		assertThat(checkPaymentStatus()).isEqualTo(new PaymentStatus(false, "Ingen utbetalning är kopplad till ärendet ännu", true));
		verifyNoInteractions(lifecareIntegratorIntegrationMock);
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
		mockPayments(List.of(unpaid(1)));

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

	private void mockPayments(final List<Payment> payments) {
		when(lifecareIntegratorIntegrationMock.getPayments(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, WINDOW_FROM, WINDOW_TO)).thenReturn(payments);
	}

	private static FinancialAssistanceView errandWithLinkedPayments(final List<String> paymentIds) {
		return new FinancialAssistanceView().data(new FinancialAssistanceData().lifecarePaymentIds(paymentIds));
	}

	private static Payment paid(final int id) {
		return new Payment().id(id).payDate(LocalDate.of(2026, 11, 3));
	}

	private static Payment unpaid(final int id) {
		return new Payment().id(id);
	}
}
