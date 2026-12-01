package se.sundsvall.drakel.integration.caremanagement;

import generated.se.sundsvall.caremanagement.ActualisationRequest;
import generated.se.sundsvall.caremanagement.ActualisationResponse;
import generated.se.sundsvall.caremanagement.CalculationRequest;
import generated.se.sundsvall.caremanagement.Errand;
import generated.se.sundsvall.caremanagement.ErrandProcessReport;
import generated.se.sundsvall.caremanagement.HouseholdIdentifiers;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import generated.se.sundsvall.caremanagement.PaymentStatusRequest;
import generated.se.sundsvall.caremanagement.PaymentStatusResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.exception.ServerProblem;
import se.sundsvall.dept44.problem.ThrowableProblem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;

@ExtendWith(MockitoExtension.class)
class CareManagementIntegrationTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = UUID.randomUUID().toString();
	// A refusal whose detail names a personal number, which must not reach the incident text.
	private static final ClientProblem REFUSAL_NAMING_A_PERSON = new ClientProblem(BAD_GATEWAY,
		"care-management error: {detail=Errand for 199001012385 not found, status=404 Not Found, title=Not Found}");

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
		doThrow(REFUSAL_NAMING_A_PERSON).when(careManagementClientMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand);

		assertThatThrownBy(() -> careManagementIntegration.updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Care management refused the update of errand '%s': ClientProblem 502 from care-management (remote 404 Not Found)".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385")
			.hasCause(REFUSAL_NAMING_A_PERSON);
	}

	@Test
	void updateErrandLetsAServerErrorThroughToBeRetried() {
		final var patchErrand = new PatchErrand().status("GRANTED");
		final var serverError = new ServerProblem(BAD_GATEWAY, "care-management error: {status=503 Service Unavailable, title=Service Unavailable}");
		doThrow(serverError).when(careManagementClientMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand);

		assertThatThrownBy(() -> careManagementIntegration.updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, patchErrand))
			.isSameAs(serverError);
	}

	@Test
	void getErrandAnswersTheErrand() {
		final var errand = new Errand().assignedUserId("caseworker");
		when(careManagementClientMock.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok(errand));

		assertThat(careManagementIntegration.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).isSameAs(errand);
	}

	@Test
	void getErrandWithoutContentIsAGatewayFaultToBeRetried() {
		when(careManagementClientMock.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> careManagementIntegration.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY))
			.hasMessageContaining("Errand '%s' came back without content".formatted(ERRAND_ID));
	}

	@Test
	void getErrandRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the read of errand '%s'".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void createNotificationSendsTheNotification() {
		final var notification = new Notification().ownerId("caseworker");

		careManagementIntegration.createNotification(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, notification);

		verify(careManagementClientMock).createNotification(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, notification);
	}

	@Test
	void createNotificationRaisesAnIncidentWhenCareManagementRefusesIt() {
		final var notification = new Notification().ownerId("caseworker");
		when(careManagementClientMock.createNotification(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, notification)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.createNotification(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, notification))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the notification on errand '%s'".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void createActualisationAnswersTheActualisationId() {
		final var request = new ActualisationRequest().errandId(ERRAND_ID);
		when(careManagementClientMock.createActualisation(MUNICIPALITY_ID, NAMESPACE, request)).thenReturn(ResponseEntity.ok(new ActualisationResponse().actualisationId(4711)));

		assertThat(careManagementIntegration.createActualisation(MUNICIPALITY_ID, NAMESPACE, request)).contains(4711);
	}

	@Test
	void createActualisationAnswersNothingWithoutABody() {
		final var request = new ActualisationRequest().errandId(ERRAND_ID);
		when(careManagementClientMock.createActualisation(MUNICIPALITY_ID, NAMESPACE, request)).thenReturn(ResponseEntity.ok().build());

		assertThat(careManagementIntegration.createActualisation(MUNICIPALITY_ID, NAMESPACE, request)).isEmpty();
	}

	@Test
	void createActualisationRaisesAnIncidentWhenCareManagementRefusesIt() {
		final var request = new ActualisationRequest().errandId(ERRAND_ID);
		when(careManagementClientMock.createActualisation(MUNICIPALITY_ID, NAMESPACE, request)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.createActualisation(MUNICIPALITY_ID, NAMESPACE, request))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the actualisation for errand '%s'".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void checkPaymentStatusAnswersTheStatus() {
		final var request = new PaymentStatusRequest().errandId(ERRAND_ID);
		final var status = new PaymentStatusResponse().effectuated(true);
		when(careManagementClientMock.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, request)).thenReturn(ResponseEntity.ok(status));

		assertThat(careManagementIntegration.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, request)).contains(status);
	}

	@Test
	void checkPaymentStatusAnswersNothingWithoutABody() {
		final var request = new PaymentStatusRequest().errandId(ERRAND_ID);
		when(careManagementClientMock.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, request)).thenReturn(ResponseEntity.ok().build());

		assertThat(careManagementIntegration.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, request)).isEmpty();
	}

	@Test
	void checkPaymentStatusRaisesAnIncidentWhenCareManagementRefusesIt() {
		final var request = new PaymentStatusRequest().errandId(ERRAND_ID);
		when(careManagementClientMock.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, request)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.checkPaymentStatus(MUNICIPALITY_ID, NAMESPACE, request))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the payment status of errand '%s'".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void getHouseholdIdentifiersAnswersTheHousehold() {
		final var household = new HouseholdIdentifiers().applicantPersonId("199001012385");
		when(careManagementClientMock.getHouseholdIdentifiers(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok(household));

		assertThat(careManagementIntegration.getHouseholdIdentifiers(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).isSameAs(household);
	}

	@Test
	void getHouseholdIdentifiersWithoutContentIsAGatewayFaultToBeRetried() {
		when(careManagementClientMock.getHouseholdIdentifiers(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> careManagementIntegration.getHouseholdIdentifiers(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY))
			.hasMessageContaining("Household of errand '%s' came back without content".formatted(ERRAND_ID));
	}

	@Test
	void getHouseholdIdentifiersRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.getHouseholdIdentifiers(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.getHouseholdIdentifiers(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the household of errand '%s'".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void prepareCalculationSendsTheRequest() {
		final var request = new CalculationRequest().errandId(ERRAND_ID);

		careManagementIntegration.prepareCalculation(MUNICIPALITY_ID, NAMESPACE, request);

		verify(careManagementClientMock).prepareCalculation(MUNICIPALITY_ID, NAMESPACE, request);
	}

	@Test
	void prepareCalculationRaisesAnIncidentWhenCareManagementRefusesIt() {
		final var request = new CalculationRequest().errandId(ERRAND_ID);
		when(careManagementClientMock.prepareCalculation(MUNICIPALITY_ID, NAMESPACE, request)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.prepareCalculation(MUNICIPALITY_ID, NAMESPACE, request))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the calculation of errand '%s'".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void reportProcessSendsTheReport() {
		final var processInstanceId = UUID.randomUUID().toString();
		final var report = new ErrandProcessReport().processStatus(ErrandProcessReport.ProcessStatusEnum.RUNNING);

		careManagementIntegration.reportProcess(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, processInstanceId, report);

		verify(careManagementClientMock).reportProcess(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, processInstanceId, report);
		verifyNoMoreInteractions(careManagementClientMock);
	}

	/** A report is no step, so a refusal must not become an incident; the caller drops it. */
	@Test
	void reportProcessLetsARefusalThrough() {
		final var processInstanceId = UUID.randomUUID().toString();
		final var report = new ErrandProcessReport();
		when(careManagementClientMock.reportProcess(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, processInstanceId, report)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.reportProcess(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, processInstanceId, report))
			.isSameAs(REFUSAL_NAMING_A_PERSON);
	}
}
