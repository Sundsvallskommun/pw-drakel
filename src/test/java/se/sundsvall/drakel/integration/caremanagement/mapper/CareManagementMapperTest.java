package se.sundsvall.drakel.integration.caremanagement.mapper;

import generated.se.sundsvall.caremanagement.ActualisationRequest;
import generated.se.sundsvall.caremanagement.CalculationRequest;
import generated.se.sundsvall.caremanagement.DayCheckBasis;
import generated.se.sundsvall.caremanagement.EconomicDecisionPeriod;
import generated.se.sundsvall.caremanagement.ErrandProcessReport;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import generated.se.sundsvall.caremanagement.PaymentStatusRequest;
import generated.se.sundsvall.caremanagement.ProcessError;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.camunda.bpm.client.task.ExternalTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.service.incomerules.DayCheckFacts;
import se.sundsvall.drakel.service.model.ProcessStateReport;
import se.sundsvall.drakel.service.model.ReportTarget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.service.model.ProcessStatus.FAILED;

class CareManagementMapperTest {

	@Test
	void toPatchErrandSetsOnlyTheStatusWhenOnlyTheStatusIsSet() {
		final var variables = Map.<String, Object>of("municipalityId", "2281", "namespace", "FINANCIAL_ASSISTANCE", "errandId", "errand-id", "status", "UNDER_REVIEW");

		assertThat(CareManagementMapper.toPatchErrand(variables)).isEqualTo(new PatchErrand().status("UNDER_REVIEW"));
	}

	@Test
	void toPatchErrandSetsEveryFieldCareManagementLetsAPatchChange() {
		final var variables = Map.<String, Object>of(
			"title", "title",
			"status", "GRANTED",
			"description", "description",
			"priority", "HIGH",
			"reporterUserId", "reporter",
			"assignedUserId", "assignee");

		assertThat(CareManagementMapper.toPatchErrand(variables)).isEqualTo(new PatchErrand()
			.title("title")
			.status("GRANTED")
			.description("description")
			.priority("HIGH")
			.reporterUserId("reporter")
			.assignedUserId("assignee"));
	}

	/** Operaton's update-errand took these too, but care-management's patch has no such fields. */
	@Test
	void toPatchErrandLeavesOutWhatCareManagementCannotPatch() {
		final var variables = Map.<String, Object>of("category", "category", "type", "type", "contactReason", "reason", "contactReasonDescription", "text");

		assertThat(CareManagementMapper.toPatchErrand(variables)).isEqualTo(new PatchErrand());
	}

	@Test
	void toPatchErrandRefusesAFieldThatIsNotAString() {
		final var variables = Map.<String, Object>of("status", 42);

		assertThatThrownBy(() -> CareManagementMapper.toPatchErrand(variables))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'status' is not a string");
	}

	@Test
	void toActualisationRequestNamesTheErrandSoCareManagementCreatesNoSecond() {
		assertThat(CareManagementMapper.toActualisationRequest("errand-id", "party-id", "2026-11"))
			.isEqualTo(new ActualisationRequest().errandId("errand-id").applicant("party-id").applicationMonth("2026-11"));
	}

	@Test
	void toPaymentStatusRequestNamesErrandApplicantAndMonth() {
		assertThat(CareManagementMapper.toPaymentStatusRequest("errand-id", "party-id", "2026-11"))
			.isEqualTo(new PaymentStatusRequest().errandId("errand-id").applicant("party-id").applicationMonth("2026-11"));
	}

	@Test
	void toNotificationIsRaisedByRakelForTheOwner() {
		assertThat(CareManagementMapper.toNotification("caseworker", "Utbetalning dröjer", "Kontrollera utbetalningen", "ERRAND"))
			.isEqualTo(new Notification()
				.ownerId("caseworker")
				.createdBy("Rakel")
				.type(Notification.TypeEnum.CREATE)
				.subType(Notification.SubTypeEnum.ERRAND)
				.description("Utbetalning dröjer")
				.content("Kontrollera utbetalningen"));
	}

	@Test
	void toNotificationIsASystemNotificationWithoutASubtype() {
		assertThat(CareManagementMapper.toNotification("caseworker", "Utbetalning dröjer", null, null))
			.extracting(Notification::getSubType, Notification::getContent)
			.containsExactly(Notification.SubTypeEnum.SYSTEM, null);
	}

	@Test
	void toNotificationRefusesASubtypeCareManagementDoesNotKnow() {
		assertThatThrownBy(() -> CareManagementMapper.toNotification("caseworker", "Utbetalning dröjer", null, "PAYMENT"))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'notificationSubType' is not a notification subtype: PAYMENT");
	}

	@Test
	void toCalculationRequestNamesTheErrandMonthAndHousehold() {
		assertThat(CareManagementMapper.toCalculationRequest("errand-id", YearMonth.of(2026, 11), "applicant-id", "co-applicant-id"))
			.isEqualTo(new CalculationRequest().errandId("errand-id").applicationMonth("2026-11").applicant("applicant-id").coApplicant("co-applicant-id"));
	}

	@ParameterizedTest
	@NullAndEmptySource
	void toCalculationRequestSendsNoBlankCoApplicant(final String coApplicant) {
		assertThat(CareManagementMapper.toCalculationRequest("errand-id", YearMonth.of(2026, 11), "applicant-id", coApplicant).getCoApplicant()).isNull();
	}

	@Test
	void toDayCheckBasisCarriesTheFacts() {
		final var facts = new DayCheckFacts(List.of(new DayCheckFacts.DecisionPeriod(LocalDate.of(2026, 10, 1), null)), 120, false);

		assertThat(CareManagementMapper.toDayCheckBasis(facts)).isEqualTo(new DayCheckBasis()
			.economicDecisionPeriods(List.of(new EconomicDecisionPeriod().fromDate(LocalDate.of(2026, 10, 1))))
			.consumedDays(120)
			.allDaysConsumed(false));
	}

	/** Facts that were not read close care-management's gate, and an empty list would say there is no decision. */
	@Test
	void toDayCheckBasisKeepsFactsThatWereNotReadNull() {
		assertThat(CareManagementMapper.toDayCheckBasis(new DayCheckFacts(null, null, null)))
			.extracting(DayCheckBasis::getEconomicDecisionPeriods, DayCheckBasis::getConsumedDays, DayCheckBasis::getAllDaysConsumed)
			.containsExactly(null, null, null);
	}

	@Test
	void toReportTargetNamesTheErrandOfTheBusinessKeyWithoutAnErrandIdVariable() {
		final var externalTask = mock(ExternalTask.class);
		when(externalTask.getVariable("municipalityId")).thenReturn("2281");
		when(externalTask.getVariable("namespace")).thenReturn("FINANCIAL_ASSISTANCE");
		when(externalTask.getBusinessKey()).thenReturn("errand-id");
		when(externalTask.getProcessInstanceId()).thenReturn("instance-id");
		when(externalTask.getProcessDefinitionKey()).thenReturn("rakel-ekonomiskt-bistand");
		when(externalTask.getId()).thenReturn("task-id");

		assertThat(CareManagementMapper.toReportTarget(externalTask))
			.isEqualTo(new ReportTarget("2281", "FINANCIAL_ASSISTANCE", "errand-id", "instance-id", "rakel-ekonomiskt-bistand", "task-id"));
	}

	@Test
	void toErrandProcessReportCarriesTheStateWithoutActivitiesOrSignals() {
		final var target = new ReportTarget("2281", "FINANCIAL_ASSISTANCE", "errand-id", "instance-id", "rakel-ekonomiskt-bistand", "task-id");
		final var report = new ProcessStateReport(FAILED, "close_errand", "Avsluta ärende", new ProcessError().code("INCIDENT").message("Timeout"));

		final var result = CareManagementMapper.toErrandProcessReport(target, report);

		assertThat(result.getProcessService()).isEqualTo("pw-drakel");
		assertThat(result.getProcessKey()).isEqualTo("rakel-ekonomiskt-bistand");
		assertThat(result.getProcessInstanceId()).isNull();
		assertThat(result.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.FAILED);
		assertThat(result.getCurrentActivityId()).isEqualTo("close_errand");
		assertThat(result.getCurrentActivityName()).isEqualTo("Avsluta ärende");
		assertThat(result.getExternalTaskId()).isEqualTo("task-id");
		assertThat(result.getError()).isEqualTo(new ProcessError().code("INCIDENT").message("Timeout"));
		assertThat(result.getErrandVersion()).isNull();
		assertThat(result.getStarted()).isNull();
		assertThat(result.getActivities()).isEmpty();
		assertThat(result.getAwaitingSignals()).isEmpty();
	}

	@Test
	void toErrandProcessReportOfAWaitStateCarriesNoTask() {
		final var target = new ReportTarget("2281", "FINANCIAL_ASSISTANCE", "errand-id", "instance-id", "rakel-ekonomiskt-bistand-nyansokan", null);

		final var result = CareManagementMapper.toErrandProcessReport(target, ProcessStateReport.waiting("handlaggare_decision", "Handläggarbeslut"));

		assertThat(result.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.WAITING);
		assertThat(result.getCurrentActivityId()).isEqualTo("handlaggare_decision");
		assertThat(result.getCurrentActivityName()).isEqualTo("Handläggarbeslut");
		assertThat(result.getExternalTaskId()).isNull();
		assertThat(result.getError()).isNull();
	}
}
