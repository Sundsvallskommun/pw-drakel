package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.Attachment;
import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.FinancialAssistanceData;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.caremanagement.PatchErrand;
import generated.se.sundsvall.lifecareintegrator.Actualisation;
import generated.se.sundsvall.lifecareintegrator.ActualisationProposal;
import generated.se.sundsvall.lifecareintegrator.ActualisationType;
import generated.se.sundsvall.lifecareintegrator.CaseService;
import generated.se.sundsvall.lifecareintegrator.Caseworker;
import generated.se.sundsvall.lifecareintegrator.CreateActualisationRequest;
import generated.se.sundsvall.lifecareintegrator.Lookup;
import generated.se.sundsvall.lifecareintegrator.Organization;
import generated.se.sundsvall.lifecareintegrator.ProposalCase;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.exception.ServerProblem;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.lifecareintegrator.LifecareIntegratorIntegration;
import se.sundsvall.drakel.integration.lifecareintegrator.model.ActualisationAttachment;

import static generated.se.sundsvall.caremanagement.Attachment.DocumentTypeEnum.APPLICATION;
import static generated.se.sundsvall.caremanagement.Attachment.DocumentTypeEnum.CASE_DATA;
import static generated.se.sundsvall.caremanagement.Attachment.DocumentTypeEnum.GENERATED;
import static generated.se.sundsvall.caremanagement.FinancialAssistanceData.ApplicationTypeEnum.NEW;
import static generated.se.sundsvall.caremanagement.FinancialAssistanceData.ApplicationTypeEnum.RENEWAL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;

@ExtendWith(MockitoExtension.class)
class ActualisationServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "FINANCIAL_ASSISTANCE";
	private static final String ERRAND_ID = "errand-id";
	private static final String APPLICANT = "party-id";
	private static final YearMonth APPLICATION_MONTH = YearMonth.of(2026, 11);
	private static final String RENEWAL_TYPE = "Ek Återansökan Digital Ekonomiskt bistånd";
	private static final String NEW_TYPE = "EK Nyansökan Digital Ekonomiskt bistånd";
	// Recorded just before midnight UTC: the 5th in Sweden, which is the intake date.
	private static final OffsetDateTime CREATED = OffsetDateTime.of(2026, 11, 4, 23, 30, 0, 0, ZoneOffset.UTC);
	private static final LocalDate INTAKE_DATE = LocalDate.of(2026, 11, 5);
	private static final byte[] CASE_DATA_PDF = "case".getBytes();
	private static final byte[] MERGED_PDF = "merged".getBytes();

	@Mock
	private CareManagementIntegration careManagementIntegrationMock;

	@Mock
	private LifecareIntegratorIntegration lifecareIntegratorIntegrationMock;

	@Captor
	private ArgumentCaptor<CreateActualisationRequest> requestCaptor;

	@Captor
	private ArgumentCaptor<Decision> decisionCaptor;

	@Captor
	private ArgumentCaptor<ActualisationAttachment> attachmentCaptor;

	private ActualisationService actualisationService;

	@BeforeEach
	void setUp() {
		final var properties = new ActualisationProperties(RENEWAL_TYPE, NEW_TYPE, "Den enskilde", "Ekonomiskt bistånd", "Ekonomiskt bistånd", 36, 1000);
		actualisationService = new ActualisationService(careManagementIntegrationMock, lifecareIntegratorIntegrationMock, properties);
	}

	@Test
	void anActualisationRecordedOnTheErrandIsAnsweredAndNothingIsCreated() {
		when(careManagementIntegrationMock.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of(
			new Decision().decisionType("PAYMENT").value("APPROVED"),
			new Decision().decisionType("ACTUALISATION").value("not an id"),
			new Decision().decisionType("ACTUALISATION").value(" 4711 ")));

		assertThat(createActualisation()).isEqualTo(4711);
		verifyNoMoreInteractions(careManagementIntegrationMock);
		verifyNoInteractions(lifecareIntegratorIntegrationMock);
	}

	@Test
	void aRenewalIsCreatedWithTheCaseworkerArchivedAndRecorded() {
		mockFirstAttempt(errand(RENEWAL));
		mockCaseworker();
		mockAttachments();
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), requestCaptor.capture())).thenReturn(12345);

		assertThat(createActualisation()).isEqualTo(12345);

		assertThat(requestCaptor.getValue()).isEqualTo(new CreateActualisationRequest()
			.partyId(APPLICANT)
			.date(INTAKE_DATE)
			.caseworkerId("4711")
			.typeId(1)
			.reasonId(11)
			.fromWhoId(21)
			.specifiesId(31)
			.workingStatusId(41)
			.serviceId(7700)
			.organisationId(52)
			.organisationUnitId("200"));
		verify(lifecareIntegratorIntegrationMock).getServices(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE.minusMonths(36), INTAKE_DATE);
		verify(lifecareIntegratorIntegrationMock).getUsers(MUNICIPALITY_ID, ERRAND_ID, 1000);
		verify(lifecareIntegratorIntegrationMock, times(2)).addActualisationAttachment(eq(MUNICIPALITY_ID), eq(ERRAND_ID), eq(12345), attachmentCaptor.capture());
		assertThat(attachmentCaptor.getAllValues()).extracting(ActualisationAttachment::documentType, ActualisationAttachment::senderType, ActualisationAttachment::title,
			ActualisationAttachment::senderName, ActualisationAttachment::fileName, ActualisationAttachment::content)
			.containsExactly(
				tuple("1", "1", "Ansökan ekonomiskt bistånd EB-1", "Draken", "EB-1_ansokan.pdf", CASE_DATA_PDF),
				tuple("1", "1", "Bilagor till ansökan EB-1", "Draken", "EB-1_bilagor.pdf", MERGED_PDF));
		verify(careManagementIntegrationMock).createDecision(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), decisionCaptor.capture());
		assertThat(decisionCaptor.getValue()).isEqualTo(new Decision()
			.decisionType("ACTUALISATION")
			.value("12345")
			.description("Actualisation created in Lifecare (id 12345). Application archived to Lifecare as EB-1_ansokan.pdf, EB-1_bilagor.pdf.")
			.createdBy("drakel"));
		verify(careManagementIntegrationMock).linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 7700);
		verify(careManagementIntegrationMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new PatchErrand().assignedUserId("annand01"));
	}

	/** The decision is the last write, so a retry after a failure before it redoes the others, which are idempotent. */
	@Test
	void theDecisionIsRecordedAfterTheArchiveTheServiceAndTheCaseworker() {
		mockFirstAttempt(errand(RENEWAL));
		mockCaseworker();
		mockAttachments();
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), any())).thenReturn(12345);

		createActualisation();

		final var inOrder = inOrder(lifecareIntegratorIntegrationMock, careManagementIntegrationMock);
		inOrder.verify(lifecareIntegratorIntegrationMock, times(2)).addActualisationAttachment(eq(MUNICIPALITY_ID), eq(ERRAND_ID), eq(12345), any());
		inOrder.verify(careManagementIntegrationMock).linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 7700);
		inOrder.verify(careManagementIntegrationMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new PatchErrand().assignedUserId("annand01"));
		inOrder.verify(careManagementIntegrationMock).createDecision(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), any());
	}

	@Test
	void aNewApplicationTakesItsOwnTypeAndLinksNoExistingCase() {
		mockFirstAttempt(errand(NEW));
		when(lifecareIntegratorIntegrationMock.getServices(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE.minusMonths(36), INTAKE_DATE)).thenReturn(List.of());
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of(new Attachment().documentType(GENERATED).fileName("other.pdf")));
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), requestCaptor.capture())).thenReturn(12345);

		assertThat(createActualisation()).isEqualTo(12345);

		assertThat(requestCaptor.getValue()).isEqualTo(new CreateActualisationRequest()
			.partyId(APPLICANT)
			.date(INTAKE_DATE)
			.typeId(2)
			.reasonId(11)
			.fromWhoId(21)
			.organisationId(52)
			.organisationUnitId("200"));
		verify(careManagementIntegrationMock).createDecision(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), decisionCaptor.capture());
		assertThat(decisionCaptor.getValue().getDescription()).isEqualTo("Actualisation created in Lifecare (id 12345). No application documents to archive.");
		verify(careManagementIntegrationMock, never()).linkLifecareService(any(), any(), any(), any());
		verify(careManagementIntegrationMock, never()).updateErrand(any(), any(), any(), any());
		verify(lifecareIntegratorIntegrationMock, never()).getUsers(any(), any(), anyInt());
	}

	@Test
	void anActualisationAnEarlierAttemptCreatedIsAdopted() {
		mockEarlierAttempt(errand(RENEWAL));
		mockCaseworker();
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.getActualisations(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE, INTAKE_DATE)).thenReturn(List.of(
			new Actualisation().id(999).type("Annan").date(INTAKE_DATE),
			new Actualisation().id(998).type(RENEWAL_TYPE).date(INTAKE_DATE.minusDays(1)),
			new Actualisation().type(RENEWAL_TYPE).date(INTAKE_DATE),
			new Actualisation().id(12345).type(" ek återansökan digital ekonomiskt bistånd").date(INTAKE_DATE).serviceId(7701)));
		when(careManagementIntegrationMock.findActualisationHolder(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 12345)).thenReturn(Optional.empty());

		assertThat(createActualisation()).isEqualTo(12345);

		verify(lifecareIntegratorIntegrationMock, never()).createActualisation(any(), any(), any());
		verify(careManagementIntegrationMock).createDecision(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), decisionCaptor.capture());
		assertThat(decisionCaptor.getValue().getDescription())
			.isEqualTo("Actualisation found in Lifecare (id 12345) - an earlier attempt had created it, so no second one was made.");
		verify(careManagementIntegrationMock).linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 7701);
		verify(careManagementIntegrationMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new PatchErrand().assignedUserId("annand01"));
		final var inOrder = inOrder(careManagementIntegrationMock);
		inOrder.verify(careManagementIntegrationMock).createDecision(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), any());
		inOrder.verify(careManagementIntegrationMock).getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID);
	}

	/** An actualisation another errand holds is that errand's, so it is no candidate of this one. */
	@Test
	void anActualisationAnotherErrandHoldsIsNotAdopted() {
		mockEarlierAttempt(errand(RENEWAL));
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenReturn(List.of());
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.getActualisations(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE, INTAKE_DATE)).thenReturn(List.of(
			new Actualisation().id(1).type(RENEWAL_TYPE).date(INTAKE_DATE),
			new Actualisation().id(2).type(RENEWAL_TYPE).date(INTAKE_DATE)));
		when(careManagementIntegrationMock.findActualisationHolder(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 1)).thenReturn(Optional.of("other-errand"));
		when(careManagementIntegrationMock.findActualisationHolder(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 2)).thenReturn(Optional.of(ERRAND_ID));

		assertThat(createActualisation()).isEqualTo(2);

		verify(lifecareIntegratorIntegrationMock, never()).createActualisation(any(), any(), any());
		verify(careManagementIntegrationMock).createDecision(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), decisionCaptor.capture());
		assertThat(decisionCaptor.getValue().getValue()).isEqualTo("2");
	}

	/**
	 * The decision comes before the archive on adoption, so a conflict uploads nothing onto another errand's actualisation.
	 */
	@Test
	void aConflictOnAnAdoptionStopsBeforeTheArchive() {
		mockEarlierAttempt(errand(RENEWAL));
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.getActualisations(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE, INTAKE_DATE)).thenReturn(List.of(
			new Actualisation().id(12345).type(RENEWAL_TYPE).date(INTAKE_DATE)));
		when(careManagementIntegrationMock.findActualisationHolder(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 12345)).thenReturn(Optional.empty());
		final var conflict = new NonRetryableException("another errand holds 12345");
		doThrow(conflict).when(careManagementIntegrationMock).createDecision(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), any());

		assertThatThrownBy(this::createActualisation).isSameAs(conflict);
		verify(careManagementIntegrationMock, never()).getAttachments(any(), any(), any());
		verify(lifecareIntegratorIntegrationMock, never()).addActualisationAttachment(any(), any(), any(), any());
	}

	@Test
	void anEarlierAttemptThatCreatedNothingIsCreatedNow() {
		mockEarlierAttempt(errand(RENEWAL));
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenReturn(List.of());
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.getActualisations(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE, INTAKE_DATE)).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), any())).thenReturn(12345);

		assertThat(createActualisation()).isEqualTo(12345);
	}

	@Test
	void severalActualisationsAnEarlierAttemptMayHaveCreatedRaiseAnIncident() {
		mockEarlierAttempt(errand(RENEWAL));
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.getActualisations(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE, INTAKE_DATE)).thenReturn(List.of(
			new Actualisation().id(1).type(RENEWAL_TYPE).date(INTAKE_DATE),
			new Actualisation().id(2).type(RENEWAL_TYPE).date(INTAKE_DATE)));
		when(careManagementIntegrationMock.findActualisationHolder(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), any())).thenReturn(Optional.empty());

		assertThatThrownBy(this::createActualisation)
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Lifecare holds 2 actualisations that an earlier attempt of this step may have created (ids 1, 2)");
		verify(lifecareIntegratorIntegrationMock, never()).createActualisation(any(), any(), any());
		verify(careManagementIntegrationMock, never()).createDecision(any(), any(), any(), any());
	}

	/** The caseworker is best effort: the actualisation is created without one. */
	@Test
	void aFailedCaseworkerLookupCreatesTheActualisationWithoutOne() {
		mockFirstAttempt(errandWithoutCreated());
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenThrow(new ServerProblem(BAD_GATEWAY, "down"));
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), requestCaptor.capture())).thenReturn(12345);

		assertThat(createActualisation()).isEqualTo(12345);

		assertThat(requestCaptor.getValue().getCaseworkerId()).isNull();
		assertThat(requestCaptor.getValue().getDate()).isEqualTo(APPLICATION_MONTH.atDay(1));
		verify(careManagementIntegrationMock, never()).updateErrand(any(), any(), any(), any());
	}

	@Test
	void aCaseworkerWithoutANetworkIdIsAssignedByTheirLifecareId() {
		mockFirstAttempt(errand(RENEWAL));
		when(lifecareIntegratorIntegrationMock.getServices(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE.minusMonths(36), INTAKE_DATE))
			.thenReturn(List.of(new CaseService().caseworker("Anna Andersson")));
		when(lifecareIntegratorIntegrationMock.getUsers(MUNICIPALITY_ID, ERRAND_ID, 1000)).thenReturn(List.of(new Caseworker().id("4711").fullName("Anna Andersson").networkUserId(" ")));
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), any())).thenReturn(12345);

		createActualisation();

		verify(careManagementIntegrationMock).updateErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new PatchErrand().assignedUserId("4711"));
	}

	@Test
	void anArchiveThatFailsPartlyIsNotedOnTheDecision() {
		mockFirstAttempt(errand(RENEWAL));
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenReturn(List.of());
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of(
			new Attachment().id("case").documentType(CASE_DATA).fileName("EB-1.pdf"),
			new Attachment().id("merged").documentType(GENERATED).fileName("sammanstallning.pdf")));
		when(careManagementIntegrationMock.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "case")).thenReturn(CASE_DATA_PDF);
		when(careManagementIntegrationMock.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "merged")).thenThrow(new ServerProblem(BAD_GATEWAY, "down"));
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), any())).thenReturn(12345);

		assertThat(createActualisation()).isEqualTo(12345);

		verify(lifecareIntegratorIntegrationMock).addActualisationAttachment(eq(MUNICIPALITY_ID), eq(ERRAND_ID), eq(12345), any());
		verify(careManagementIntegrationMock).createDecision(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), decisionCaptor.capture());
		assertThat(decisionCaptor.getValue().getDescription()).isEqualTo("Actualisation created in Lifecare (id 12345). Archiving the application to Lifecare FAILED: ServerProblem");
	}

	@Test
	void aProposalWithoutAnyTypeRaisesAnIncidentWithoutCreating() {
		when(careManagementIntegrationMock.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand(RENEWAL));
		when(careManagementIntegrationMock.markActualisationRequested(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(true);
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, APPLICANT)).thenReturn(new ActualisationProposal());

		assertThatThrownBy(this::createActualisation)
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Lifecare's actualisation proposal for errand 'errand-id' offers no actualisation type");
		verify(lifecareIntegratorIntegrationMock, never()).getActualisations(any(), any(), any(), any(), any());
		verify(lifecareIntegratorIntegrationMock, never()).createActualisation(any(), any(), any());
	}

	@Test
	void aConflictOnTheDecisionRaisesTheIncident() {
		mockFirstAttempt(errand(RENEWAL));
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenReturn(List.of());
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), any())).thenReturn(12345);
		final var conflict = new NonRetryableException("another errand holds 12345");
		doThrow(conflict).when(careManagementIntegrationMock).createDecision(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(ERRAND_ID), any());

		assertThatThrownBy(this::createActualisation).isSameAs(conflict);
		verify(careManagementIntegrationMock).linkLifecareService(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 7700);
	}

	private Integer createActualisation() {
		return actualisationService.createActualisation(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT, APPLICATION_MONTH);
	}

	private void mockFirstAttempt(final FinancialAssistanceView errand) {
		mockErrandAndProposal(errand);
		when(careManagementIntegrationMock.markActualisationRequested(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(false);
	}

	private void mockEarlierAttempt(final FinancialAssistanceView errand) {
		mockErrandAndProposal(errand);
		when(careManagementIntegrationMock.markActualisationRequested(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(true);
	}

	private void mockErrandAndProposal(final FinancialAssistanceView errand) {
		when(careManagementIntegrationMock.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand);
		when(lifecareIntegratorIntegrationMock.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, APPLICANT)).thenReturn(proposal());
	}

	private void mockCaseworker() {
		when(lifecareIntegratorIntegrationMock.getServices(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE.minusMonths(36), INTAKE_DATE)).thenReturn(List.of(
			new CaseService().caseworker("Closed Caseworker").startDate(LocalDate.of(2026, 6, 1)).endDate(LocalDate.of(2026, 11, 4)),
			new CaseService().caseworker("Old Caseworker").startDate(LocalDate.of(2025, 1, 1)),
			new CaseService().caseworker(" ").startDate(LocalDate.of(2026, 10, 1)),
			new CaseService().caseworker(" Anna Andersson ").startDate(LocalDate.of(2026, 3, 1)).endDate(INTAKE_DATE)));
		when(lifecareIntegratorIntegrationMock.getUsers(MUNICIPALITY_ID, ERRAND_ID, 1000)).thenReturn(List.of(
			new Caseworker().id("1").fullName("Anna Andersson").disabled(true),
			new Caseworker().id("2").fullName("Bengt Bengtsson"),
			new Caseworker().id("4711").fullName("anna andersson ").networkUserId("annand01")));
	}

	private void mockAttachments() {
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of(
			new Attachment().id("application").documentType(APPLICATION).fileName("sammanstallning.pdf"),
			new Attachment().id("case").documentType(CASE_DATA).fileName("EB-1.pdf"),
			new Attachment().id("case-2").documentType(CASE_DATA).fileName("EB-1-2.pdf"),
			new Attachment().id("merged").documentType(GENERATED).fileName("sammanstallning.pdf")));
		when(careManagementIntegrationMock.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "case")).thenReturn(CASE_DATA_PDF);
		when(careManagementIntegrationMock.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "merged")).thenReturn(MERGED_PDF);
	}

	private static FinancialAssistanceView errand(final FinancialAssistanceData.ApplicationTypeEnum applicationType) {
		return new FinancialAssistanceView().errandNumber("EB-1").created(CREATED).data(new FinancialAssistanceData().applicationType(applicationType));
	}

	private static FinancialAssistanceView errandWithoutCreated() {
		return new FinancialAssistanceView().errandNumber("EB-1");
	}

	private static ActualisationProposal proposal() {
		final var reasons = List.of(new Lookup().id(10).name("Annat"), new Lookup().id(11).name("Ekonomiskt bistånd"));
		final var fromWho = List.of(new Lookup().id(21).name("Den enskilde"));
		return new ActualisationProposal()
			.actualisationTypes(List.of(
				new ActualisationType().id(1).name(RENEWAL_TYPE).specifyTypeMandatory(true).workingStatus(true).reasons(reasons).fromWho(fromWho)
					.serviceTypes(List.of(new Lookup().id(27))).investigationTypes(List.of(new Lookup().id(5))),
				new ActualisationType().id(2).name(NEW_TYPE).reasons(reasons).fromWho(fromWho)
					.serviceTypes(List.of()).investigationTypes(List.of(new Lookup().id(5)))))
			.specifyTypes(List.of(new Lookup().id(31)))
			.workingStatus(List.of(new Lookup().id(0).name(""), new Lookup().id(41).name("Arbetssökande")))
			.organizations(List.of(new Organization().id(51).unitId("100").name("Annan"), new Organization().id(52).unitId("200").name("Ekonomiskt bistånd")))
			.services(List.of(new ProposalCase().id(7700).type(27)))
			.investigations(List.of(new ProposalCase().id(8800).type(5)));
	}
}
