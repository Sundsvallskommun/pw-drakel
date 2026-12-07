package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.FinancialAssistanceData;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.lifecareintegrator.Payment;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.lifecareintegrator.LifecareIntegratorIntegration;
import se.sundsvall.drakel.service.model.PaymentStatus;

import static java.util.Comparator.naturalOrder;
import static se.sundsvall.drakel.configuration.ClockConfiguration.SWEDISH_TIME;
import static se.sundsvall.drakel.service.calendar.WorkingDayCalendar.plusWorkingDays;

/**
 * Reads whether the Lifecare payments of a granted errand have been paid out. Makes no payment: Draken registers it and
 * links it to the errand. Lifecare is the authority, and a payment counts as paid only once Lifecare reports a pay date
 * for it.
 */
@Service
public class PaymentStatusService {

	static final String DETAIL_NONE_LINKED = "Ingen utbetalning är kopplad till ärendet ännu";
	static final String DETAIL_LINKED_NOT_PAID = "%d av %d kopplade utbetalningar är inte utbetalda i Lifecare ännu";

	static final String DECISION_TYPE_PAYMENT = "PAYMENT";
	static final int DEADLINE_WORKING_DAYS = 3;
	// A payment registered for a coming pay day is dated ahead of the day the step runs.
	static final int WINDOW_MONTHS_AHEAD = 1;

	private final CareManagementIntegration careManagementIntegration;
	private final LifecareIntegratorIntegration lifecareIntegratorIntegration;
	private final Clock clock;

	PaymentStatusService(final CareManagementIntegration careManagementIntegration, final LifecareIntegratorIntegration lifecareIntegratorIntegration, final Clock clock) {
		this.careManagementIntegration = careManagementIntegration;
		this.lifecareIntegratorIntegration = lifecareIntegratorIntegration;
		this.clock = clock;
	}

	/**
	 * Paid when every payment linked to the errand has a pay date in Lifecare. Overdue is the day after the deadline, three
	 * working days after the payment decision.
	 */
	public PaymentStatus checkPaymentStatus(final String municipalityId, final String namespace, final String errandId, final String applicant, final YearMonth applicationMonth) {
		final var errand = careManagementIntegration.getFinancialAssistance(municipalityId, namespace, errandId);
		final var today = LocalDate.now(clock);
		final var deadline = plusWorkingDays(getDecisionDay(municipalityId, namespace, errandId, today), DEADLINE_WORKING_DAYS);
		final var overdue = today.isAfter(deadline);

		final var linked = getLinkedPaymentIds(errand);
		if (linked.isEmpty()) {
			return new PaymentStatus(false, DETAIL_NONE_LINKED, overdue);
		}
		final var payments = getPayments(municipalityId, errandId, applicant, applicationMonth, today);
		return checkLinkedPayments(linked, payments, overdue);
	}

	private PaymentStatus checkLinkedPayments(final List<String> linked, final List<Payment> payments, final boolean overdue) {
		final Map<String, LocalDate> paid = payments.stream()
			.filter(payment -> payment.getId() != null && payment.getPayDate() != null)
			.collect(Collectors.toMap(payment -> String.valueOf(payment.getId()), Payment::getPayDate, (first, second) -> first));
		final var unpaid = linked.stream()
			.filter(id -> !paid.containsKey(id))
			.count();
		if (unpaid > 0) {
			return new PaymentStatus(false, DETAIL_LINKED_NOT_PAID.formatted(unpaid, linked.size()), overdue);
		}
		return new PaymentStatus(true, "", false);
	}

	/** The month before the application month, when payments are often made, to a month past today. */
	private List<Payment> getPayments(final String municipalityId, final String errandId, final String applicant, final YearMonth applicationMonth, final LocalDate today) {
		final var to = applicationMonth.atEndOfMonth();
		final var ahead = today.plusMonths(WINDOW_MONTHS_AHEAD);
		final LocalDate end;
		if (ahead.isAfter(to)) {
			end = ahead;
		} else {
			end = to;
		}
		return lifecareIntegratorIntegration.getPayments(municipalityId, errandId, applicant, applicationMonth.minusMonths(1).atDay(1), end);
	}

	/**
	 * The earliest payment decision's date, or the day it was recorded; today when there is none, so a gap only postpones.
	 */
	private LocalDate getDecisionDay(final String municipalityId, final String namespace, final String errandId, final LocalDate today) {
		return careManagementIntegration.getDecisions(municipalityId, namespace, errandId).stream()
			.filter(decision -> DECISION_TYPE_PAYMENT.equals(decision.getDecisionType()))
			.map(PaymentStatusService::toDecisionDay)
			.filter(Objects::nonNull)
			.min(naturalOrder())
			.orElse(today);
	}

	private static LocalDate toDecisionDay(final Decision decision) {
		return Optional.ofNullable(decision.getDecisionDate())
			.or(() -> Optional.ofNullable(decision.getCreated()).map(created -> created.atZoneSameInstant(SWEDISH_TIME).toLocalDate()))
			.orElse(null);
	}

	private static List<String> getLinkedPaymentIds(final FinancialAssistanceView errand) {
		return Optional.ofNullable(errand.getData())
			.map(FinancialAssistanceData::getLifecarePaymentIds)
			.orElseGet(List::of);
	}
}
