package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.ActualisationRequest;
import generated.se.sundsvall.caremanagement.PaymentStatusRequest;
import generated.se.sundsvall.caremanagement.PaymentStatusResponse;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.service.model.PaymentStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinancialAssistanceServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "errand-id";
	private static final String APPLICANT = "party-id";
	private static final String APPLICATION_MONTH = "2026-11";

	@Mock
	private CareManagementIntegration careManagementIntegrationMock;

	@InjectMocks
	private FinancialAssistanceService financialAssistanceService;

	@Test
	void createActualisationNamesTheErrand() {
		final var request = new ActualisationRequest().errandId(ERRAND_ID).applicant(APPLICANT).applicationMonth(APPLICATION_MONTH);
		when(careManagementIntegrationMock.createActualisation(MUNICIPALITY_ID, NAMESPACE, request)).thenReturn(Optional.of(4711));

		assertThat(financialAssistanceService.createActualisation(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT, APPLICATION_MONTH)).contains(4711);
	}

	@Test
	void checkPaymentStatusAnswersWhatCareManagementSays() {
		final var request = new PaymentStatusRequest().errandId(ERRAND_ID).applicant(APPLICANT).applicationMonth(APPLICATION_MONTH);
		when(careManagementIntegrationMock.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, request))
			.thenReturn(Optional.of(new PaymentStatusResponse().effectuated(true).detail("2 av 2 utbetalningar gjorda").overdue(false)));

		assertThat(financialAssistanceService.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT, APPLICATION_MONTH))
			.isEqualTo(new PaymentStatus(true, "2 av 2 utbetalningar gjorda", false));
	}

	@Test
	void checkPaymentStatusTakesWhatCareManagementLeavesOutAsNotPaid() {
		final var request = new PaymentStatusRequest().errandId(ERRAND_ID).applicant(APPLICANT).applicationMonth(APPLICATION_MONTH);
		when(careManagementIntegrationMock.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, request)).thenReturn(Optional.of(new PaymentStatusResponse().overdue(true)));

		assertThat(financialAssistanceService.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT, APPLICATION_MONTH))
			.isEqualTo(new PaymentStatus(false, "", true));
	}

	@Test
	void checkPaymentStatusWithoutAnAnswerIsNotPaid() {
		final var request = new PaymentStatusRequest().errandId(ERRAND_ID).applicant(APPLICANT).applicationMonth(APPLICATION_MONTH);
		when(careManagementIntegrationMock.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, request)).thenReturn(Optional.empty());

		assertThat(financialAssistanceService.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT, APPLICATION_MONTH))
			.isEqualTo(new PaymentStatus(false, "", false));
	}
}
