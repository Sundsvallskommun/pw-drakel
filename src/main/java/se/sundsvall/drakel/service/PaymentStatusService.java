package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.FinancialAssistanceData;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.lifecareintegrator.Payment;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.lifecareintegrator.LifecareIntegratorIntegration;
import se.sundsvall.drakel.service.model.PaymentStatus;

import static java.util.Comparator.naturalOrder;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.configuration.ClockConfiguration.SWEDISH_TIME;
import static se.sundsvall.drakel.service.calendar.WorkingDayCalendar.plusWorkingDays;
import static se.sundsvall.drakel.service.mapper.ActualisationMapper.toFinancialAssistanceServiceId;

/**
 * Reads whether the Lifecare payments of a granted errand have been paid out. Makes no payment: Draken registers it.
 * Lifecare is the authority, and a payment counts as paid only once Lifecare reports a pay date for it.
 */
@Service
public class PaymentStatusService {

	static final String DETAIL_NO_SERVICE = "Ärendets insats i Lifecare är okänd – utbetalningen kan inte kontrolleras";
	static final String DETAIL_NONE_ON_SERVICE = "Ingen utbetalning för %s hittas på ärendets insats i Lifecare ännu";
	static final String DETAIL_ON_SERVICE_NOT_PAID = "%d av %d utbetalningar på ärendets insats är inte utbetalda i Lifecare ännu";
	static final String DETAIL_LINKED_NOT_PAID = "%d av %d kopplade utbetalningar är inte utbetalda i Lifecare ännu";

	static final String DECISION_TYPE_PAYMENT = "PAYMENT";
	static final int DEADLINE_WORKING_DAYS = 3;
	// A payment registered for a coming pay day is dated ahead of the day the step runs.
	static final int WINDOW_MONTHS_AHEAD = 1;

	private static final Logger LOG = LoggerFactory.getLogger(PaymentStatusService.class);

	private final CareManagementIntegration careManagementIntegration;
	private final LifecareIntegratorIntegration lifecareIntegratorIntegration;
	private final ActualisationProperties actualisationProperties;
	private final Clock clock;

	PaymentStatusService(final CareManagementIntegration careManagementIntegration, final LifecareIntegratorIntegration lifecareIntegratorIntegration,
		final ActualisationProperties actualisationProperties, final Clock clock) {
		this.careManagementIntegration = careManagementIntegration;
		this.lifecareIntegratorIntegration = lifecareIntegratorIntegration;
		this.actualisationProperties = actualisationProperties;
		this.clock = clock;
	}

	/**
	 * The payments linked to the errand must all be paid. An errand with none linked is paid when the applicant's
	 * payments on the errand's Lifecare service for the application month are, less those another errand holds; they are
	 * then linked to the errand. Overdue is the day after the deadline, three working days after the payment decision.
	 */
	public PaymentStatus checkPaymentStatus(final String municipalityId, final String namespace, final String errandId, final String applicant, final YearMonth applicationMonth) {
		final var errand = careManagementIntegration.getFinancialAssistance(municipalityId, namespace, errandId);
		final var today = LocalDate.now(clock);
		final var deadline = plusWorkingDays(getDecisionDay(municipalityId, namespace, errandId, today), DEADLINE_WORKING_DAYS);
		final var overdue = today.isAfter(deadline);

		final var linked = getLinkedPaymentIds(errand);
		if (!linked.isEmpty()) {
			final var payments = getPayments(municipalityId, errandId, applicant, applicationMonth, today);
			return checkLinkedPayments(linked, payments, overdue);
		}

		final var serviceId = getOrResolveServiceId(municipalityId, namespace, errandId, applicant, errand);
		if (serviceId.isEmpty()) {
			return new PaymentStatus(false, DETAIL_NO_SERVICE, overdue);
		}
		final var payments = getPayments(municipalityId, errandId, applicant, applicationMonth, today);
		return checkPaymentsOnTheService(municipalityId, namespace, errandId, serviceId.get(), applicationMonth, payments, overdue);
	}

	private PaymentStatus checkPaymentsOnTheService(final String municipalityId, final String namespace, final String errandId, final Integer serviceId,
		final YearMonth applicationMonth, final List<Payment> payments, final boolean overdue) {

		final var monthKey = applicationMonth.toString();
		final var onTheService = payments.stream()
			.filter(payment -> payment.getId() != null)
			.filter(payment -> serviceId.equals(payment.getServiceId()))
			.filter(payment -> StringUtils.hasText(payment.getConcernedMonth()) && payment.getConcernedMonth().contains(monthKey))
			.toList();
		if (onTheService.isEmpty()) {
			return new PaymentStatus(false, DETAIL_NONE_ON_SERVICE.formatted(monthKey), overdue);
		}

		final var claimedElsewhere = careManagementIntegration.getLifecarePaymentsClaimedElsewhere(municipalityId, namespace, errandId, toDistinctIds(onTheService));
		final var own = onTheService.stream()
			.filter(payment -> !claimedElsewhere.contains(String.valueOf(payment.getId())))
			.toList();
		if (own.isEmpty()) {
			return new PaymentStatus(false, DETAIL_NONE_ON_SERVICE.formatted(monthKey), overdue);
		}
		final var unpaid = own.stream()
			.filter(payment -> payment.getPayDate() == null)
			.count();
		if (unpaid > 0) {
			return new PaymentStatus(false, DETAIL_ON_SERVICE_NOT_PAID.formatted(unpaid, own.size()), overdue);
		}

		final var ownIds = toDistinctIds(own);
		careManagementIntegration.linkLifecarePayments(municipalityId, namespace, errandId, ownIds);

		// A payment the caseworker linked while this ran counts as well: the errand is paid only when that one is too.
		final var linkedNow = getLinkedPaymentIds(careManagementIntegration.getFinancialAssistance(municipalityId, namespace, errandId));
		if (!new HashSet<>(ownIds).containsAll(linkedNow)) {
			return checkLinkedPayments(linkedNow, payments, overdue);
		}
		return new PaymentStatus(true, "", false);
	}

	private static List<String> toDistinctIds(final List<Payment> payments) {
		return payments.stream()
			.map(payment -> String.valueOf(payment.getId()))
			.distinct()
			.toList();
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

	/**
	 * The errand's service, or the applicant's open financial assistance service in Lifecare, which is then set on the
	 * errand. Empty when the person has none or the Lifecare lookup failed: the next run tries again. Setting it on the
	 * errand is no lookup: a refusal raises an incident and a server error is retried.
	 */
	private Optional<Integer> getOrResolveServiceId(final String municipalityId, final String namespace, final String errandId, final String applicant,
		final FinancialAssistanceView errand) {
		if (errand.getLifecareServiceId() != null) {
			return Optional.of(errand.getLifecareServiceId());
		}
		final Optional<Integer> resolved;
		try {
			resolved = toFinancialAssistanceServiceId(lifecareIntegratorIntegration.getActualisationProposal(municipalityId, errandId, applicant), actualisationProperties.type());
		} catch (final RuntimeException e) {
			LOG.warn("Could not look up the Lifecare service of errand {} ({}); the next run tries again", sanitizeForLogging(errandId), e.getClass().getSimpleName());
			return Optional.empty();
		}
		resolved.ifPresent(serviceId -> careManagementIntegration.linkLifecareService(municipalityId, namespace, errandId, serviceId));
		return resolved;
	}
}
