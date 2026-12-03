package se.sundsvall.drakel.integration.caremanagement;

import generated.se.sundsvall.caremanagement.Attachment;
import generated.se.sundsvall.caremanagement.CalculationRequest;
import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.Errand;
import generated.se.sundsvall.caremanagement.ErrandProcessReport;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.caremanagement.HouseholdIdentifiers;
import generated.se.sundsvall.caremanagement.Notification;
import generated.se.sundsvall.caremanagement.PatchErrand;
import java.util.List;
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
import se.sundsvall.drakel.integration.caremanagement.model.ActualisationHolder;
import se.sundsvall.drakel.integration.caremanagement.model.LifecarePaymentClaims;
import se.sundsvall.drakel.integration.caremanagement.model.LifecarePaymentIds;
import se.sundsvall.drakel.integration.caremanagement.model.LifecareServiceLink;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@ExtendWith(MockitoExtension.class)
class CareManagementIntegrationTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = UUID.randomUUID().toString();
	// A refusal whose detail names a personal number, which must not reach the incident text.
	private static final ClientProblem REFUSAL_NAMING_A_PERSON = new ClientProblem(BAD_GATEWAY,
		"care-management error: {detail=Errand for 199001012385 not found, status=404 Not Found, title=Not Found}");
	private static final ClientProblem CONFLICT_ANSWER = new ClientProblem(CONFLICT, "care-management error: {status=409 Conflict, title=Conflict}");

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
	void getFinancialAssistanceAnswersTheErrand() {
		final var view = new FinancialAssistanceView().lifecareServiceId(7700);
		when(careManagementClientMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok(view));

		assertThat(careManagementIntegration.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).isSameAs(view);
	}

	@Test
	void getFinancialAssistanceWithoutContentIsAGatewayFaultToBeRetried() {
		when(careManagementClientMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> careManagementIntegration.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void getFinancialAssistanceRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the read of financial assistance errand '%s'".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void getDecisionsAnswersTheDecisions() {
		final var decision = new Decision().decisionType("PAYMENT");
		when(careManagementClientMock.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok(List.of(decision)));

		assertThat(careManagementIntegration.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).containsExactly(decision);
	}

	@Test
	void getDecisionsWithoutContentIsAGatewayFaultToBeRetried() {
		when(careManagementClientMock.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> careManagementIntegration.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void getDecisionsRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the read of the decisions of errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void createDecisionSendsTheDecision() {
		final var decision = new Decision().decisionType("ACTUALISATION").value("12345");

		careManagementIntegration.createDecision(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, decision);

		verify(careManagementClientMock).createDecision(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, decision);
	}

	/** Another errand already holds the actualisation, which a person has to sort out. */
	@Test
	void createDecisionRaisesAnIncidentNamingTheConflict() {
		final var decision = new Decision().decisionType("ACTUALISATION").value("12345");
		when(careManagementClientMock.createDecision(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, decision)).thenThrow(CONFLICT_ANSWER);

		assertThatThrownBy(() -> careManagementIntegration.createDecision(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, decision))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Care management refused the ACTUALISATION decision on errand '%s': another errand holds 12345".formatted(ERRAND_ID));
	}

	@Test
	void createDecisionRaisesAnIncidentWhenCareManagementRefusesIt() {
		final var decision = new Decision().decisionType("ACTUALISATION").value("12345");
		when(careManagementClientMock.createDecision(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, decision)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.createDecision(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, decision))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the decision on errand '%s'".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void getAttachmentsAnswersTheAttachments() {
		final var attachment = new Attachment().fileName("EB-1.pdf");
		when(careManagementClientMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok(List.of(attachment)));

		assertThat(careManagementIntegration.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).containsExactly(attachment);
	}

	@Test
	void getAttachmentsWithoutContentIsAGatewayFaultToBeRetried() {
		when(careManagementClientMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> careManagementIntegration.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void getAttachmentsRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the read of the attachments of errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void getAttachmentFileAnswersTheContent() {
		final var content = "pdf".getBytes();
		when(careManagementClientMock.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "attachment")).thenReturn(ResponseEntity.ok(content));

		assertThat(careManagementIntegration.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "attachment")).isSameAs(content);
	}

	@Test
	void getAttachmentFileWithoutContentIsAGatewayFaultToBeRetried() {
		when(careManagementClientMock.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "attachment")).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> careManagementIntegration.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "attachment"))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void getAttachmentFileRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "attachment")).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "attachment"))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the read of attachment 'attachment' of errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void linkLifecareServiceSendsTheServiceId() {
		careManagementIntegration.linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 7700);

		verify(careManagementClientMock).linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new LifecareServiceLink(7700));
	}

	@Test
	void linkLifecareServiceRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new LifecareServiceLink(7700))).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 7700))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the Lifecare service of errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void getLifecarePaymentsClaimedElsewhereAnswersThePaymentsAnotherErrandHolds() {
		when(careManagementClientMock.getLifecarePaymentClaims(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new LifecarePaymentIds(List.of("1", "2"))))
			.thenReturn(ResponseEntity.ok(new LifecarePaymentClaims(List.of("2"))));

		assertThat(careManagementIntegration.getLifecarePaymentsClaimedElsewhere(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, List.of("1", "2"))).containsExactly("2");
	}

	@Test
	void getLifecarePaymentsClaimedElsewhereReadsNoListAsNone() {
		when(careManagementClientMock.getLifecarePaymentClaims(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new LifecarePaymentIds(List.of("1"))))
			.thenReturn(ResponseEntity.ok(new LifecarePaymentClaims(null)));

		assertThat(careManagementIntegration.getLifecarePaymentsClaimedElsewhere(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, List.of("1"))).isEmpty();
	}

	@Test
	void getLifecarePaymentsClaimedElsewhereWithoutContentIsAGatewayFault() {
		when(careManagementClientMock.getLifecarePaymentClaims(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new LifecarePaymentIds(List.of("1")))).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> careManagementIntegration.getLifecarePaymentsClaimedElsewhere(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, List.of("1")))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void getLifecarePaymentsClaimedElsewhereRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.getLifecarePaymentClaims(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new LifecarePaymentIds(List.of("1")))).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.getLifecarePaymentsClaimedElsewhere(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, List.of("1")))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the Lifecare payment claims of errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void linkLifecarePaymentsLinksTheWholeListInOneCall() {
		careManagementIntegration.linkLifecarePayments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, List.of("1", "2"));

		verify(careManagementClientMock).linkLifecarePayments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new LifecarePaymentIds(List.of("1", "2")));
		verifyNoMoreInteractions(careManagementClientMock);
	}

	/** Another errand linked one since the claims were read; the retry reads them again. */
	@Test
	void linkLifecarePaymentsLetsAConflictThroughToBeRetried() {
		when(careManagementClientMock.linkLifecarePayments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new LifecarePaymentIds(List.of("1")))).thenThrow(CONFLICT_ANSWER);

		assertThatThrownBy(() -> careManagementIntegration.linkLifecarePayments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, List.of("1"))).isSameAs(CONFLICT_ANSWER);
	}

	@Test
	void linkLifecarePaymentsRaisesAnIncidentWhenCareManagementRefusesThem() {
		when(careManagementClientMock.linkLifecarePayments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new LifecarePaymentIds(List.of("1")))).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.linkLifecarePayments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, List.of("1")))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the Lifecare payments of errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void findActualisationHolderAnswersTheErrandThatHoldsIt() {
		when(careManagementClientMock.getActualisationHolder(MUNICIPALITY_ID, NAMESPACE, 12345)).thenReturn(ResponseEntity.ok(new ActualisationHolder("other-errand")));

		assertThat(careManagementIntegration.findActualisationHolder(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 12345)).contains("other-errand");
	}

	@Test
	void findActualisationHolderAnswersNothingWhenNoErrandHoldsIt() {
		when(careManagementClientMock.getActualisationHolder(MUNICIPALITY_ID, NAMESPACE, 12345)).thenThrow(new ClientProblem(NOT_FOUND, "care-management error"));

		assertThat(careManagementIntegration.findActualisationHolder(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 12345)).isEmpty();
	}

	@Test
	void findActualisationHolderWithoutContentIsAGatewayFault() {
		when(careManagementClientMock.getActualisationHolder(MUNICIPALITY_ID, NAMESPACE, 12345)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> careManagementIntegration.findActualisationHolder(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 12345))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void findActualisationHolderRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.getActualisationHolder(MUNICIPALITY_ID, NAMESPACE, 12345)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.findActualisationHolder(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 12345))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the holder of actualisation 12345 for errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void markActualisationRequestedAnswersFalseTheFirstTime() {
		assertThat(careManagementIntegration.markActualisationRequested(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).isFalse();

		verify(careManagementClientMock).markActualisationRequested(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID);
	}

	@Test
	void markActualisationRequestedAnswersTrueWhenAnEarlierAttemptMarkedIt() {
		when(careManagementClientMock.markActualisationRequested(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenThrow(CONFLICT_ANSWER);

		assertThat(careManagementIntegration.markActualisationRequested(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).isTrue();
	}

	@Test
	void markActualisationRequestedRaisesAnIncidentWhenCareManagementRefusesIt() {
		when(careManagementClientMock.markActualisationRequested(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> careManagementIntegration.markActualisationRequested(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Care management refused the actualisation request of errand '%s'".formatted(ERRAND_ID));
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
