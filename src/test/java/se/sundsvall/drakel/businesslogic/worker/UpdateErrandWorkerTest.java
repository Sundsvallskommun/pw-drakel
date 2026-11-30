package se.sundsvall.drakel.businesslogic.worker;

import java.util.HashMap;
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
import se.sundsvall.drakel.service.ErrandService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@ExtendWith(MockitoExtension.class)
class UpdateErrandWorkerTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "errand-id";

	@Mock
	private FailureHandler failureHandlerMock;

	@Mock
	private ErrandService errandServiceMock;

	@Mock
	private ExternalTask externalTaskMock;

	@Mock
	private ExternalTaskService externalTaskServiceMock;

	@InjectMocks
	private UpdateErrandWorker worker;

	@Test
	void updatesTheErrandWithTheVariablesOfTheStep() {
		final Map<String, Object> variables = Map.of(PROCESS_VARIABLE_MUNICIPALITY_ID, MUNICIPALITY_ID, PROCESS_VARIABLE_NAMESPACE, NAMESPACE, "status", "GRANTED");
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn(MUNICIPALITY_ID);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn(NAMESPACE);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_ERRAND_ID)).thenReturn(ERRAND_ID);
		when(externalTaskMock.getAllVariables()).thenReturn(variables);

		final var result = worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock);

		assertThat(result).isEmpty();
		verify(errandServiceMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, variables);
		verifyNoInteractions(failureHandlerMock);
	}

	/** A variable the model does not map is missing on every retry, so the step goes straight to an incident. */
	@ParameterizedTest
	@ValueSource(strings = {
		PROCESS_VARIABLE_MUNICIPALITY_ID, PROCESS_VARIABLE_NAMESPACE, PROCESS_VARIABLE_ERRAND_ID
	})
	void raisesAnIncidentWithoutCallingCareManagementWhenAVariableIsMissing(final String missing) {
		final var present = new HashMap<>(Map.of(PROCESS_VARIABLE_MUNICIPALITY_ID, MUNICIPALITY_ID, PROCESS_VARIABLE_NAMESPACE, NAMESPACE, PROCESS_VARIABLE_ERRAND_ID, ERRAND_ID));
		present.remove(missing);
		present.forEach((name, value) -> lenient().when(externalTaskMock.getVariable(name)).thenReturn(value));

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable '%s' is missing".formatted(missing));
		verifyNoInteractions(errandServiceMock);
	}

	@Test
	void subscribesToItsOwnTopicWithTheLockThatCoversTheTimeouts() {
		final var subscription = UpdateErrandWorker.class.getAnnotation(ExternalTaskSubscription.class);

		assertThat(subscription.topicName()).isEqualTo("UpdateErrandTask");
		assertThat(subscription.lockDuration()).isEqualTo(AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS);
	}
}
