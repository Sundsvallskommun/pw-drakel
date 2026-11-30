package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.PatchErrand;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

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
}
