package se.sundsvall.drakel.integration.caremanagement;

import generated.se.sundsvall.caremanagement.PatchErrand;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.exception.ServerProblem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;

@ExtendWith(MockitoExtension.class)
class CareManagementIntegrationTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = UUID.randomUUID().toString();

	@Mock
	private CareManagementClient careManagementClientMock;

	@InjectMocks
	private CareManagementIntegration careManagementIntegration;

	@Test
	void updateErrandSendsThePatch() {
		final var patchErrand = new PatchErrand().status("GRANTED");

		careManagementIntegration.updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand);

		verify(careManagementClientMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand);
		verifyNoMoreInteractions(careManagementClientMock);
	}

	/** A retry would get the same answer, and care-management's text stays out of the incident. */
	@Test
	void updateErrandRaisesAnIncidentWhenCareManagementRefusesIt() {
		final var patchErrand = new PatchErrand().status("GRANTED");
		final var refusal = new ClientProblem(BAD_GATEWAY,
			"care-management error: {detail=Errand for 199001012385 not found, status=404 Not Found, title=Not Found}");
		doThrow(refusal).when(careManagementClientMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand);

		assertThatThrownBy(() -> careManagementIntegration.updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Care management refused the update of errand '%s': ClientProblem 502 from care-management (remote 404 Not Found)".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385")
			.hasCause(refusal);
	}

	@Test
	void updateErrandLetsAServerErrorThroughToBeRetried() {
		final var patchErrand = new PatchErrand().status("GRANTED");
		final var serverError = new ServerProblem(BAD_GATEWAY, "care-management error: {status=503 Service Unavailable, title=Service Unavailable}");
		doThrow(serverError).when(careManagementClientMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand);

		assertThatThrownBy(() -> careManagementIntegration.updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand))
			.isSameAs(serverError);
	}
}
