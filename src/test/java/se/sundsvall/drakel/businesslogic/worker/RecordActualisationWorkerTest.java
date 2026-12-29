package se.sundsvall.drakel.businesslogic.worker;

import generated.se.sundsvall.caremanagement.ProcessActivity;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.service.ActualisationService;
import se.sundsvall.drakel.service.ProcessReportService;

import static generated.se.sundsvall.caremanagement.ProcessActivity.SeverityEnum.INFO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@ExtendWith(MockitoExtension.class)
class RecordActualisationWorkerTest {

	private static final Map<String, Object> VARIABLES = Map.of(
		PROCESS_VARIABLE_MUNICIPALITY_ID, "2281",
		PROCESS_VARIABLE_NAMESPACE, "FINANCIAL_ASSISTANCE",
		PROCESS_VARIABLE_ERRAND_ID, "errand-id",
		PROCESS_VARIABLE_APPLICANT, "applicant-id",
		"actualisationId", 4711,
		"lifecareServiceId", 7700,
		"caseworkerUserId", "annand01");

	@Mock
	private ProcessReportService processReportServiceMock;

	@Mock
	private FailureHandler failureHandlerMock;

	@Mock
	private ActualisationService actualisationServiceMock;

	@Mock
	private ExternalTask externalTaskMock;

	@Mock
	private ExternalTaskService externalTaskServiceMock;

	@InjectMocks
	private RecordActualisationWorker worker;

	@Test
	void recordsTheActualisationAndReportsTheArchiveAtTheStep() {
		mockVariables(VARIABLES);
		when(externalTaskMock.getActivityId()).thenReturn("RecordActualisation");
		when(actualisationServiceMock.recordActualisation("2281", "FINANCIAL_ASSISTANCE", "errand-id", "applicant-id", 4711, 7700, "annand01")).thenReturn(archiveActivity());

		assertThat(worker.executeStep(externalTaskMock)).isEqualTo(new StepResult(Map.of(), List.of(archiveActivity().activityId("RecordActualisation"))));
		verifyNoInteractions(failureHandlerMock);
	}

	/** An actualisation already recorded on the errand carries no service or caseworker. */
	@Test
	void recordsAnActualisationWithoutServiceOrCaseworker() {
		final var variables = new HashMap<>(VARIABLES);
		variables.remove("lifecareServiceId");
		variables.remove("caseworkerUserId");
		mockVariables(variables);
		when(actualisationServiceMock.recordActualisation("2281", "FINANCIAL_ASSISTANCE", "errand-id", "applicant-id", 4711, null, null)).thenReturn(archiveActivity());

		assertThat(worker.executeBusinessLogic(externalTaskMock)).isEmpty();
	}

	@Test
	void completesTheTaskWithoutVariablesAndReportsTheActivity() {
		mockVariables(VARIABLES);
		when(externalTaskMock.getActivityId()).thenReturn("RecordActualisation");
		when(actualisationServiceMock.recordActualisation("2281", "FINANCIAL_ASSISTANCE", "errand-id", "applicant-id", 4711, 7700, "annand01")).thenReturn(archiveActivity());

		worker.execute(externalTaskMock, externalTaskServiceMock);

		verify(externalTaskServiceMock).complete(externalTaskMock, Map.of());
		verify(processReportServiceMock).reportStepCompleted(externalTaskMock, List.of(archiveActivity().activityId("RecordActualisation")));
		verifyNoInteractions(failureHandlerMock);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		PROCESS_VARIABLE_MUNICIPALITY_ID, PROCESS_VARIABLE_NAMESPACE, PROCESS_VARIABLE_ERRAND_ID, PROCESS_VARIABLE_APPLICANT, "actualisationId"
	})
	void raisesAnIncidentWithoutRecordingWhenAVariableIsMissing(final String missing) {
		final var present = new HashMap<>(VARIABLES);
		present.remove(missing);
		mockVariables(present);

		assertThatThrownBy(() -> worker.executeStep(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable '%s' is missing".formatted(missing));
		verifyNoInteractions(actualisationServiceMock);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"actualisationId", "lifecareServiceId"
	})
	void raisesAnIncidentWithoutRecordingWhenAnIdIsNoInteger(final String name) {
		final var variables = new HashMap<>(VARIABLES);
		variables.put(name, "4711");
		mockVariables(variables);

		assertThatThrownBy(() -> worker.executeStep(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable '%s' is not an integer".formatted(name));
		verifyNoInteractions(actualisationServiceMock);
	}

	@Test
	void subscribesToItsOwnTopicWithTheLockThatCoversTheTimeouts() {
		final var subscription = RecordActualisationWorker.class.getAnnotation(ExternalTaskSubscription.class);

		assertThat(subscription.topicName()).isEqualTo("RecordActualisationTask");
		assertThat(subscription.lockDuration()).isEqualTo(AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS);
	}

	private void mockVariables(final Map<String, Object> variables) {
		when(externalTaskMock.getVariable(anyString())).thenAnswer(invocation -> variables.get(invocation.getArgument(0)));
	}

	private static ProcessActivity archiveActivity() {
		return new ProcessActivity("ARCHIVE", OffsetDateTime.parse("2026-11-10T10:00:00Z")).severity(INFO).message("No application documents to archive.");
	}
}
