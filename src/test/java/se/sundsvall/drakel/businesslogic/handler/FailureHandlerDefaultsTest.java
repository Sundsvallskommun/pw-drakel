package se.sundsvall.drakel.businesslogic.handler;

import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import se.sundsvall.dept44.requestid.RequestId;
import se.sundsvall.drakel.Application;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = Application.class)
@ActiveProfiles("junit")
class FailureHandlerDefaultsTest {

	@Autowired
	private FailureHandler failureHandler;

	private final ExternalTask externalTask = mock(ExternalTask.class);

	private final ExternalTaskService externalTaskService = mock(ExternalTaskService.class);

	@BeforeEach
	void setUp() {
		RequestId.init("req-1");
	}

	@AfterEach
	void tearDown() {
		RequestId.reset();
	}

	@Test
	void defaultsToThreeAttemptsAndTenSecondsBetweenThem() {
		when(externalTask.getId()).thenReturn("task-1");
		when(externalTask.getRetries()).thenReturn(null);

		failureHandler.handleException(externalTaskService, externalTask, "boom");

		verify(externalTaskService).handleFailure("task-1", "boom. Attempt 1 of 3, x-request-id req-1", null, 2, 10000L);
		verifyNoMoreInteractions(externalTaskService);
	}
}
