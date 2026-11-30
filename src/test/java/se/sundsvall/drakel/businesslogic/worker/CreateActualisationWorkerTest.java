package se.sundsvall.drakel.businesslogic.worker;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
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
import se.sundsvall.drakel.service.FinancialAssistanceService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@ExtendWith(MockitoExtension.class)
class CreateActualisationWorkerTest {

	private static final Map<String, String> VARIABLES = Map.of(
		PROCESS_VARIABLE_MUNICIPALITY_ID, "2281",
		PROCESS_VARIABLE_NAMESPACE, "FINANCIAL_ASSISTANCE",
		PROCESS_VARIABLE_ERRAND_ID, "errand-id",
		"applicant", "party-id",
		"applicationMonth", "2026-11");

	@Mock
	private FailureHandler failureHandlerMock;

	@Mock
	private FinancialAssistanceService financialAssistanceServiceMock;

	@Mock
	private ExternalTask externalTaskMock;

	@Mock
	private ExternalTaskService externalTaskServiceMock;

	@InjectMocks
	private CreateActualisationWorker worker;

	@Test
	void createsTheActualisationAndHandsBackItsId() {
		VARIABLES.forEach((name, value) -> when(externalTaskMock.getVariable(name)).thenReturn(value));
		when(financialAssistanceServiceMock.createActualisation("2281", "FINANCIAL_ASSISTANCE", "errand-id", "party-id", "2026-11")).thenReturn(Optional.of(4711));

		assertThat(worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock)).isEqualTo(Map.of("actualisationId", 4711));
		verifyNoInteractions(failureHandlerMock);
	}

	@Test
	void handsBackNothingWhenCareManagementNamesNoActualisation() {
		VARIABLES.forEach((name, value) -> when(externalTaskMock.getVariable(name)).thenReturn(value));
		when(financialAssistanceServiceMock.createActualisation("2281", "FINANCIAL_ASSISTANCE", "errand-id", "party-id", "2026-11")).thenReturn(Optional.empty());

		assertThat(worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock)).isEmpty();
	}

	/** Without the errand care-management cannot tell that an earlier attempt already created the actualisation. */
	@ParameterizedTest
	@ValueSource(strings = {
		PROCESS_VARIABLE_MUNICIPALITY_ID, PROCESS_VARIABLE_NAMESPACE, PROCESS_VARIABLE_ERRAND_ID, "applicant", "applicationMonth"
	})
	void raisesAnIncidentWithoutCallingCareManagementWhenAVariableIsMissing(final String missing) {
		final var present = new HashMap<>(VARIABLES);
		present.remove(missing);
		present.forEach((name, value) -> lenient().when(externalTaskMock.getVariable(name)).thenReturn(value));

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable '%s' is missing".formatted(missing));
		verifyNoInteractions(financialAssistanceServiceMock);
	}

	@Test
	void subscribesToItsOwnTopicWithTheLockThatCoversTheTimeouts() {
		final var subscription = CreateActualisationWorker.class.getAnnotation(ExternalTaskSubscription.class);

		assertThat(subscription.topicName()).isEqualTo("CreateActualisationTask");
		assertThat(subscription.lockDuration()).isEqualTo(AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS);
	}
}
