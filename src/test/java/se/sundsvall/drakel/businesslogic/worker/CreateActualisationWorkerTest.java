package se.sundsvall.drakel.businesslogic.worker;

import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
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
import se.sundsvall.drakel.service.model.CreatedActualisation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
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
	private ActualisationService actualisationServiceMock;

	@Mock
	private ExternalTask externalTaskMock;

	@InjectMocks
	private CreateActualisationWorker worker;

	@Test
	void createsTheActualisationAndHandsBackWhatTheRecordStepNeeds() {
		mockVariables(VARIABLES);
		when(actualisationServiceMock.createActualisation("2281", "FINANCIAL_ASSISTANCE", "errand-id", "party-id", YearMonth.of(2026, 11)))
			.thenReturn(new CreatedActualisation(4711, true, 7700, "annand01"));

		assertThat(worker.executeBusinessLogic(externalTaskMock)).isEqualTo(Map.of(
			"actualisationId", 4711,
			"actualisationCreated", true,
			"lifecareServiceId", 7700,
			"caseworkerUserId", "annand01"));
		verifyNoInteractions(failureHandlerMock);
	}

	@Test
	void handsBackAnActualisationAlreadyRecordedWithoutServiceOrCaseworker() {
		mockVariables(VARIABLES);
		when(actualisationServiceMock.createActualisation("2281", "FINANCIAL_ASSISTANCE", "errand-id", "party-id", YearMonth.of(2026, 11)))
			.thenReturn(new CreatedActualisation(4711, false, null, null));

		final var expected = new HashMap<String, Object>();
		expected.put("actualisationId", 4711);
		expected.put("actualisationCreated", false);
		expected.put("lifecareServiceId", null);
		expected.put("caseworkerUserId", null);
		assertThat(worker.executeBusinessLogic(externalTaskMock)).isEqualTo(expected);
	}

	/** Without the errand a retry cannot tell that an earlier attempt already recorded the actualisation. */
	@ParameterizedTest
	@ValueSource(strings = {
		PROCESS_VARIABLE_MUNICIPALITY_ID, PROCESS_VARIABLE_NAMESPACE, PROCESS_VARIABLE_ERRAND_ID, "applicant", "applicationMonth"
	})
	void raisesAnIncidentWithoutCallingLifecareWhenAVariableIsMissing(final String missing) {
		final var present = new HashMap<>(VARIABLES);
		present.remove(missing);
		mockVariables(present);

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable '%s' is missing".formatted(missing));
		verifyNoInteractions(actualisationServiceMock);
	}

	@Test
	void raisesAnIncidentWhenTheApplicationMonthIsNoMonth() {
		final var variables = new HashMap<>(VARIABLES);
		variables.put("applicationMonth", "2026-13");
		mockVariables(variables);

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'applicationMonth' is not a month (yyyy-MM)");
		verifyNoInteractions(actualisationServiceMock);
	}

	@Test
	void subscribesToItsOwnTopicWithTheLockThatCoversTheTimeouts() {
		final var subscription = CreateActualisationWorker.class.getAnnotation(ExternalTaskSubscription.class);

		assertThat(subscription.topicName()).isEqualTo("CreateActualisationTask");
		assertThat(subscription.lockDuration()).isEqualTo(AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS);
	}

	private void mockVariables(final Map<String, String> variables) {
		when(externalTaskMock.getVariable(anyString())).thenAnswer(invocation -> variables.get(invocation.getArgument(0)));
	}
}
