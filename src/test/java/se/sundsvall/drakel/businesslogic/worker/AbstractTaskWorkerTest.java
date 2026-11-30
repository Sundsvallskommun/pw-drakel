package se.sundsvall.drakel.businesslogic.worker;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.drakel.businesslogic.handler.FailureHandler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AbstractTaskWorkerTest {

	private static final String UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

	@Mock
	private ExternalTask externalTask;

	@Mock
	private ExternalTaskService externalTaskService;

	private static class TestWorker extends AbstractTaskWorker {

		private final Function<ExternalTask, Map<String, Object>> businessLogic;

		TestWorker(final Function<ExternalTask, Map<String, Object>> businessLogic) {
			super(new FailureHandler(3, 10000L));
			this.businessLogic = businessLogic;
		}

		@Override
		protected Map<String, Object> executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
			return businessLogic.apply(externalTask);
		}
	}

	@Test
	void completesTaskWithReturnedVariables() {
		final Map<String, Object> variables = Map.of("decision", "approved", "amount", 1200);

		new TestWorker(task -> variables).execute(externalTask, externalTaskService);

		verify(externalTaskService).complete(externalTask, Map.of("decision", "approved", "amount", 1200));
		verifyNoMoreInteractions(externalTaskService);
	}

	@Test
	void completesTaskWithoutVariablesWhenNoneReturned() {
		new TestWorker(task -> Map.of()).execute(externalTask, externalTaskService);

		verify(externalTaskService).complete(externalTask, Map.of());
		verifyNoMoreInteractions(externalTaskService);
	}

	@Test
	void usesRequestIdProcessVariableDuringRun() {
		final var requestIdDuringRun = new AtomicReference<String>();
		when(externalTask.getVariable("requestId")).thenReturn("the-request-id");

		new TestWorker(task -> {
			requestIdDuringRun.set(RequestId.get());
			return Map.of();
		}).execute(externalTask, externalTaskService);

		assertThat(requestIdDuringRun).hasValue("the-request-id");
		verify(externalTaskService).complete(externalTask, Map.of());
		verifyNoMoreInteractions(externalTaskService);
	}

	@Test
	void createsOwnRequestIdWhenProcessHasNone() {
		final var requestIdDuringRun = new AtomicReference<String>();
		when(externalTask.getVariable("requestId")).thenReturn(null);

		new TestWorker(task -> {
			requestIdDuringRun.set(RequestId.get());
			return Map.of();
		}).execute(externalTask, externalTaskService);

		assertThat(requestIdDuringRun.get()).matches(UUID_PATTERN);
		verify(externalTaskService).complete(externalTask, Map.of());
		verifyNoMoreInteractions(externalTaskService);
	}

	@Test
	void clearsRequestIdAfterRun() {
		when(externalTask.getVariable("requestId")).thenReturn("the-request-id");

		new TestWorker(task -> Map.of()).execute(externalTask, externalTaskService);

		assertThat(RequestId.get()).isNull();
		verify(externalTaskService).complete(externalTask, Map.of());
		verifyNoMoreInteractions(externalTaskService);
	}

	@Test
	void eachRunGetsItsOwnRequestIdWhenProcessHasNone() {
		final var first = new AtomicReference<String>();
		final var second = new AtomicReference<String>();

		new TestWorker(task -> {
			first.set(RequestId.get());
			return Map.of();
		}).execute(externalTask, externalTaskService);
		new TestWorker(task -> {
			second.set(RequestId.get());
			return Map.of();
		}).execute(externalTask, externalTaskService);

		assertThat(first.get()).matches(UUID_PATTERN);
		assertThat(second.get()).matches(UUID_PATTERN).isNotEqualTo(first.get());
		verify(externalTaskService, times(2)).complete(externalTask, Map.of());
		verifyNoMoreInteractions(externalTaskService);
	}
}
