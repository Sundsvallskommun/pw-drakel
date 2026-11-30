package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.Errand;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ErrandServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "errand-id";

	@Mock
	private CareManagementIntegration careManagementIntegrationMock;

	@InjectMocks
	private ErrandService errandService;

	@Test
	void updateErrandPatchesTheFieldsTheStepSets() {
		final var variables = Map.<String, Object>of("municipalityId", MUNICIPALITY_ID, "namespace", NAMESPACE, "status", "CLOSED");

		errandService.updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, variables);

		verify(careManagementIntegrationMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new PatchErrand().status("CLOSED"));
		verifyNoMoreInteractions(careManagementIntegrationMock);
	}

	@Test
	void notifyAssignedCaseworkerNotifiesTheCaseworkerTheErrandIsAssignedToNow() {
		when(careManagementIntegrationMock.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(new Errand().assignedUserId("caseworker"));

		errandService.notifyAssignedCaseworker(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "Utbetalning dröjer", "Kontrollera utbetalningen", "ERRAND");

		verify(careManagementIntegrationMock).createNotification(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new Notification()
			.ownerId("caseworker")
			.createdBy("Rakel")
			.type(Notification.TypeEnum.CREATE)
			.subType(Notification.SubTypeEnum.ERRAND)
			.description("Utbetalning dröjer")
			.content("Kontrollera utbetalningen"));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = " ")
	void notifyAssignedCaseworkerRaisesAnIncidentForAnErrandWithoutCaseworker(final String caseworker) {
		when(careManagementIntegrationMock.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(new Errand().assignedUserId(caseworker));

		assertThatThrownBy(() -> errandService.notifyAssignedCaseworker(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "Utbetalning dröjer", null, null))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Errand 'errand-id' has no assigned caseworker to notify");
		verify(careManagementIntegrationMock, never()).createNotification(any(), any(), any(), any());
	}
}
