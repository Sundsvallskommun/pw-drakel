package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.ErrandProcessReport;
import generated.se.sundsvall.caremanagement.ProcessActivity;
import generated.se.sundsvall.operaton.ProcessInstanceDto;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.camunda.bpm.client.task.ExternalTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.exception.ServerProblem;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;
import se.sundsvall.drakel.integration.operaton.WaitState;
import se.sundsvall.drakel.service.model.ProcessStateReport;
import se.sundsvall.drakel.service.model.ReportTarget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@ExtendWith(MockitoExtension.class)
class ProcessReportServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "errand-id";
	private static final String PROCESS_INSTANCE_ID = "instance-id";
	private static final String PROCESS_KEY = "rakel-ekonomiskt-bistand-nyansokan";
	private static final String DEFINITION_ID = "rakel-ekonomiskt-bistand-nyansokan:1:3c3755ad";
	private static final String EXTERNAL_TASK_ID = "task-id";
	private static final ReportTarget TARGET = new ReportTarget(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, PROCESS_INSTANCE_ID, PROCESS_KEY, null);
	private static final List<ProcessActivity> ACTIVITIES = List.of(new ProcessActivity("ARCHIVE", OffsetDateTime.parse("2026-11-10T10:00:00Z")).message("No application documents to archive."));

	@Mock
	private CareManagementIntegration careManagementIntegrationMock;

	@Mock
	private OperatonIntegration operatonIntegrationMock;

	@Mock
	private ExternalTask externalTaskMock;

	@Captor
	private ArgumentCaptor<ErrandProcessReport> reportCaptor;

	@InjectMocks
	private ProcessReportService processReportService;

	@Test
	void reportStartedReportsTheMessageTheNewInstanceWaitsFor() {
		when(operatonIntegrationMock.findWaitState(PROCESS_INSTANCE_ID, DEFINITION_ID)).thenReturn(Optional.of(new WaitState("handlaggare_decision", "Caseworker decision")));

		processReportService.reportStarted(TARGET, DEFINITION_ID);

		final var report = captureReport();
		assertThat(report.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.WAITING);
		assertThat(report.getCurrentActivityId()).isEqualTo("handlaggare_decision");
		assertThat(report.getCurrentActivityName()).isEqualTo("Caseworker decision");
		assertThat(report.getProcessKey()).isEqualTo(PROCESS_KEY);
		assertThat(report.getProcessService()).isEqualTo("pw-drakel");
		assertThat(report.getExternalTaskId()).isNull();
	}

	/** The step the instance went on to reports RUNNING for itself. */
	@Test
	void reportStartedReportsNothingForAnInstanceOnAStep() {
		when(operatonIntegrationMock.findWaitState(PROCESS_INSTANCE_ID, DEFINITION_ID)).thenReturn(Optional.empty());

		processReportService.reportStarted(TARGET, DEFINITION_ID);

		verifyNoInteractions(careManagementIntegrationMock);
	}

	@Test
	void reportStartedDropsAReportThatCannotBeRead() {
		when(operatonIntegrationMock.findWaitState(PROCESS_INSTANCE_ID, DEFINITION_ID)).thenThrow(new ServerProblem(BAD_GATEWAY, "Operaton is down"));

		assertThatNoException().isThrownBy(() -> processReportService.reportStarted(TARGET, DEFINITION_ID));

		verifyNoInteractions(careManagementIntegrationMock);
	}

	@Test
	void reportRunningPlacesTheReportAtTheTaskAndNamesIt() {
		mockExternalTask();
		when(externalTaskMock.getActivityId()).thenReturn("close_errand");
		when(operatonIntegrationMock.getActivityName(DEFINITION_ID, "close_errand")).thenReturn("Close errand");

		processReportService.reportRunning(externalTaskMock);

		final var report = captureReport();
		assertThat(report.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.RUNNING);
		assertThat(report.getCurrentActivityId()).isEqualTo("close_errand");
		assertThat(report.getCurrentActivityName()).isEqualTo("Close errand");
		assertThat(report.getExternalTaskId()).isEqualTo(EXTERNAL_TASK_ID);
		assertThat(report.getError()).isNull();
		assertThat(report.getActivities()).isEmpty();
	}

	@Test
	void reportPlacesAFailureAtTheTaskWithItsError() {
		mockExternalTask();
		when(externalTaskMock.getActivityId()).thenReturn("close_errand");

		processReportService.report(externalTaskMock, ProcessStateReport.failed("INCIDENT", "Timeout"));

		final var report = captureReport();
		assertThat(report.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.FAILED);
		assertThat(report.getCurrentActivityId()).isEqualTo("close_errand");
		assertThat(report.getCurrentActivityName()).isNull();
		assertThat(report.getExternalTaskId()).isEqualTo(EXTERNAL_TASK_ID);
		assertThat(report.getError().getCode()).isEqualTo("INCIDENT");
		assertThat(report.getError().getMessage()).isEqualTo("Timeout");
	}

	/** Whatever the report says has already happened, so a refused report must not fail the caller. */
	@Test
	void reportDropsAReportCareManagementRefuses() {
		mockExternalTask();
		when(externalTaskMock.getActivityId()).thenReturn("close_errand");
		doThrow(new ClientProblem(BAD_REQUEST, "care-management error")).when(careManagementIntegrationMock).reportProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(PROCESS_INSTANCE_ID), any());

		assertThatNoException().isThrownBy(() -> processReportService.reportRunning(externalTaskMock));
	}

	@Test
	void reportStepCompletedReportsCompletedForAnInstanceThatEnded() {
		mockExternalTask();
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenReturn(Optional.empty());

		processReportService.reportStepCompleted(externalTaskMock, ACTIVITIES);

		final var report = captureReport();
		assertThat(report.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.COMPLETED);
		assertThat(report.getCurrentActivityId()).isNull();
		assertThat(report.getExternalTaskId()).isEqualTo(EXTERNAL_TASK_ID);
		assertThat(report.getActivities()).isEqualTo(ACTIVITIES);
	}

	@Test
	void reportStepCompletedReportsTheMessageARunningInstanceWaitsFor() {
		mockExternalTask();
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenReturn(Optional.of(new ProcessInstanceDto().id(PROCESS_INSTANCE_ID)));
		when(operatonIntegrationMock.findWaitState(PROCESS_INSTANCE_ID, DEFINITION_ID)).thenReturn(Optional.of(new WaitState("handlaggare_decision", "Caseworker decision")));

		processReportService.reportStepCompleted(externalTaskMock, ACTIVITIES);

		final var report = captureReport();
		assertThat(report.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.WAITING);
		assertThat(report.getCurrentActivityId()).isEqualTo("handlaggare_decision");
		assertThat(report.getCurrentActivityName()).isEqualTo("Caseworker decision");
		assertThat(report.getExternalTaskId()).isNull();
		assertThat(report.getActivities()).isEqualTo(ACTIVITIES);
	}

	/** care-management holds the step as working until its task reports a second time. */
	@Test
	void reportStepCompletedReportsRunningAtTheTaskForAnInstanceThatRunsOn() {
		mockExternalTask();
		when(externalTaskMock.getActivityId()).thenReturn("check_payment");
		when(operatonIntegrationMock.getActivityName(DEFINITION_ID, "check_payment")).thenReturn("Kontrollera utbetalning");
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenReturn(Optional.of(new ProcessInstanceDto().id(PROCESS_INSTANCE_ID)));
		when(operatonIntegrationMock.findWaitState(PROCESS_INSTANCE_ID, DEFINITION_ID)).thenReturn(Optional.empty());

		processReportService.reportStepCompleted(externalTaskMock, ACTIVITIES);

		final var report = captureReport();
		assertThat(report.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.RUNNING);
		assertThat(report.getCurrentActivityId()).isEqualTo("check_payment");
		assertThat(report.getCurrentActivityName()).isEqualTo("Kontrollera utbetalning");
		assertThat(report.getExternalTaskId()).isEqualTo(EXTERNAL_TASK_ID);
		assertThat(report.getActivities()).isEqualTo(ACTIVITIES);
	}

	@Test
	void reportStepCompletedDropsAReportThatCannotBeRead() {
		mockExternalTask();
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenThrow(new ServerProblem(BAD_GATEWAY, "Operaton is down"));

		assertThatNoException().isThrownBy(() -> processReportService.reportStepCompleted(externalTaskMock, ACTIVITIES));

		verifyNoInteractions(careManagementIntegrationMock);
	}

	/** A withdrawal that raced the step ended the instance, and care-management must not stay on the step's RUNNING. */
	@Test
	void reportTaskGoneReportsCompletedForAnInstanceThatEnded() {
		mockExternalTask();
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenReturn(Optional.empty());

		processReportService.reportTaskGone(externalTaskMock);

		final var report = captureReport();
		assertThat(report.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.COMPLETED);
		assertThat(report.getProcessKey()).isEqualTo(PROCESS_KEY);
	}

	@Test
	void reportTaskGoneReportsNothingForAnInstanceThatRunsOn() {
		mockExternalTask();
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenReturn(Optional.of(new ProcessInstanceDto().id(PROCESS_INSTANCE_ID)));
		when(operatonIntegrationMock.findWaitState(PROCESS_INSTANCE_ID, DEFINITION_ID)).thenReturn(Optional.empty());

		processReportService.reportTaskGone(externalTaskMock);

		verifyNoInteractions(careManagementIntegrationMock);
	}

	@Test
	void reportTaskGoneDropsAReportThatCannotBeRead() {
		mockExternalTask();
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenThrow(new ServerProblem(BAD_GATEWAY, "Operaton is down"));

		assertThatNoException().isThrownBy(() -> processReportService.reportTaskGone(externalTaskMock));

		verifyNoInteractions(careManagementIntegrationMock);
	}

	/** The step the message leads to reports for itself. */
	@Test
	void reportCompletedOrWaitStateAfterACorrelationReportsNothingForAnInstanceThatRunsOn() {
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenReturn(Optional.of(new ProcessInstanceDto().id(PROCESS_INSTANCE_ID)));
		when(operatonIntegrationMock.findWaitState(PROCESS_INSTANCE_ID, DEFINITION_ID)).thenReturn(Optional.empty());

		processReportService.reportCompletedOrWaitState(TARGET, DEFINITION_ID);

		verifyNoInteractions(careManagementIntegrationMock);
	}

	@Test
	void reportCompletedOrWaitStateAfterACorrelationReportsCompletedForAnInstanceThatEnded() {
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenReturn(Optional.empty());

		processReportService.reportCompletedOrWaitState(TARGET, DEFINITION_ID);

		final var report = captureReport();
		assertThat(report.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.COMPLETED);
		assertThat(report.getProcessKey()).isEqualTo(PROCESS_KEY);
		assertThat(report.getExternalTaskId()).isNull();
	}

	@Test
	void reportCompletedOrWaitStateAfterACorrelationReportsTheMessageTheInstanceWaitsFor() {
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenReturn(Optional.of(new ProcessInstanceDto().id(PROCESS_INSTANCE_ID)));
		when(operatonIntegrationMock.findWaitState(PROCESS_INSTANCE_ID, DEFINITION_ID)).thenReturn(Optional.of(new WaitState("handlaggare_decision", null)));

		processReportService.reportCompletedOrWaitState(TARGET, DEFINITION_ID);

		final var report = captureReport();
		assertThat(report.getProcessStatus()).isEqualTo(ErrandProcessReport.ProcessStatusEnum.WAITING);
		assertThat(report.getCurrentActivityId()).isEqualTo("handlaggare_decision");
	}

	@Test
	void reportCompletedOrWaitStateDropsAReportThatCannotBeRead() {
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenThrow(new ServerProblem(BAD_GATEWAY, "Operaton is down"));

		assertThatNoException().isThrownBy(() -> processReportService.reportCompletedOrWaitState(TARGET, DEFINITION_ID));

		verifyNoInteractions(careManagementIntegrationMock);
	}

	@Test
	void reportCompletedOrWaitStateDropsAReportCareManagementRefuses() {
		when(operatonIntegrationMock.findProcessInstance(PROCESS_INSTANCE_ID)).thenReturn(Optional.empty());
		doThrow(new ServerProblem(BAD_GATEWAY, "care-management error")).when(careManagementIntegrationMock).reportProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(PROCESS_INSTANCE_ID), any());

		assertThatNoException().isThrownBy(() -> processReportService.reportCompletedOrWaitState(TARGET, DEFINITION_ID));
	}

	private void mockExternalTask() {
		when(externalTaskMock.getVariable("municipalityId")).thenReturn(MUNICIPALITY_ID);
		when(externalTaskMock.getVariable("namespace")).thenReturn(NAMESPACE);
		when(externalTaskMock.getBusinessKey()).thenReturn(ERRAND_ID);
		when(externalTaskMock.getProcessInstanceId()).thenReturn(PROCESS_INSTANCE_ID);
		when(externalTaskMock.getProcessDefinitionKey()).thenReturn(PROCESS_KEY);
		when(externalTaskMock.getProcessDefinitionId()).thenReturn(DEFINITION_ID);
		when(externalTaskMock.getId()).thenReturn(EXTERNAL_TASK_ID);
	}

	private ErrandProcessReport captureReport() {
		verify(careManagementIntegrationMock).reportProcess(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), eq(PROCESS_INSTANCE_ID), reportCaptor.capture());
		verifyNoMoreInteractions(careManagementIntegrationMock);
		return reportCaptor.getValue();
	}
}
