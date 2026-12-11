package se.sundsvall.drakel.businesslogic.worker;

import java.time.LocalDate;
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
import se.sundsvall.drakel.service.IncomeBasisService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICANT;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_APPLICATION_MONTH;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.drakel.Constants.PROCESS_VARIABLE_NAMESPACE;

@ExtendWith(MockitoExtension.class)
class PrepareIncomeBasisWorkerTest {

	private static final Map<String, String> VARIABLES = Map.of(
		PROCESS_VARIABLE_MUNICIPALITY_ID, "2281",
		PROCESS_VARIABLE_NAMESPACE, "FINANCIAL_ASSISTANCE",
		PROCESS_VARIABLE_ERRAND_ID, "errand-id",
		PROCESS_VARIABLE_APPLICANT, "party-id",
		PROCESS_VARIABLE_APPLICATION_MONTH, "2026-06",
		"fromDate", "2026-04-01",
		"toDate", "2026-06-30");

	@Mock
	private FailureHandler failureHandlerMock;

	@Mock
	private IncomeBasisService incomeBasisServiceMock;

	@Mock
	private ExternalTask externalTaskMock;

	@InjectMocks
	private PrepareIncomeBasisWorker worker;

	/** The agency data leaves as an HTTP body; the only thing the process keeps is whether it could be read. */
	@Test
	void writesNothingButTheSsbtekErrorFlagToTheProcess() {
		final var present = new HashMap<>(VARIABLES);
		present.put("coApplicant", "co-party-id");
		mockVariables(present);
		when(failureHandlerMock.isLastAttempt(externalTaskMock)).thenReturn(false);
		when(incomeBasisServiceMock.prepareIncomeBasis("2281", "FINANCIAL_ASSISTANCE", "errand-id", "party-id", "co-party-id", YearMonth.of(2026, 6),
			LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30), false)).thenReturn(true);

		assertThat(worker.executeBusinessLogic(externalTaskMock)).isEqualTo(Map.of("ssbtekError", true));
	}

	@Test
	void tellsTheServiceWhenTheRunIsTheLastAttempt() {
		mockVariables(VARIABLES);
		when(failureHandlerMock.isLastAttempt(externalTaskMock)).thenReturn(true);
		when(incomeBasisServiceMock.prepareIncomeBasis("2281", "FINANCIAL_ASSISTANCE", "errand-id", "party-id", null, YearMonth.of(2026, 6),
			LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30), true)).thenReturn(false);

		assertThat(worker.executeBusinessLogic(externalTaskMock)).isEqualTo(Map.of("ssbtekError", false));
	}

	@ParameterizedTest
	@ValueSource(strings = {
		PROCESS_VARIABLE_MUNICIPALITY_ID, PROCESS_VARIABLE_NAMESPACE, PROCESS_VARIABLE_ERRAND_ID, PROCESS_VARIABLE_APPLICANT, PROCESS_VARIABLE_APPLICATION_MONTH,
		"fromDate", "toDate"
	})
	void raisesAnIncidentWithoutPreparingTheBasisWhenAVariableIsMissing(final String missing) {
		final var present = new HashMap<>(VARIABLES);
		present.remove(missing);
		mockVariables(present);

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable '%s' is missing".formatted(missing));
		verifyNoInteractions(incomeBasisServiceMock);
	}

	@Test
	void raisesAnIncidentWithoutPreparingTheBasisWhenTheCoApplicantIsNotAString() {
		final var present = new HashMap<String, Object>(VARIABLES);
		present.put("coApplicant", 42);
		mockVariables(present);

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'coApplicant' is not a string");
		verifyNoInteractions(incomeBasisServiceMock);
	}

	@Test
	void raisesAnIncidentWithoutPreparingTheBasisWhenTheApplicationMonthIsNoMonth() {
		final var present = new HashMap<>(VARIABLES);
		present.put(PROCESS_VARIABLE_APPLICATION_MONTH, "2026-13");
		mockVariables(present);

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable 'applicationMonth' is not a month (yyyy-MM)");
		verifyNoInteractions(incomeBasisServiceMock);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"fromDate", "toDate"
	})
	void raisesAnIncidentWithoutPreparingTheBasisWhenADateIsNoDate(final String name) {
		final var present = new HashMap<>(VARIABLES);
		present.put(name, "2026-06");
		mockVariables(present);

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Process variable '%s' is not a date (yyyy-MM-dd)".formatted(name));
		verifyNoInteractions(incomeBasisServiceMock);
	}

	@Test
	void subscribesToItsOwnTopicWithTheLockThatCoversTheTimeouts() {
		final var subscription = PrepareIncomeBasisWorker.class.getAnnotation(ExternalTaskSubscription.class);

		assertThat(subscription.topicName()).isEqualTo("PrepareIncomeBasisTask");
		assertThat(subscription.lockDuration()).isEqualTo(AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS);
	}

	private void mockVariables(final Map<String, ?> variables) {
		when(externalTaskMock.getVariable(anyString())).thenAnswer(invocation -> variables.get(invocation.getArgument(0)));
	}
}
