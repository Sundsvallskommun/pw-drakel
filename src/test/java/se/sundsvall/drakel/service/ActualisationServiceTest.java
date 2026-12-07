package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.Attachment;
import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.FinancialAssistanceData;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.caremanagement.ProcessActivity;
import generated.se.sundsvall.lifecareintegrator.ActualisationProposal;
import generated.se.sundsvall.lifecareintegrator.ActualisationType;
import generated.se.sundsvall.lifecareintegrator.CaseService;
import generated.se.sundsvall.lifecareintegrator.Caseworker;
import generated.se.sundsvall.lifecareintegrator.CreateActualisationRequest;
import generated.se.sundsvall.lifecareintegrator.Lookup;
import generated.se.sundsvall.lifecareintegrator.Organization;
import generated.se.sundsvall.lifecareintegrator.ProposalCase;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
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
import se.sundsvall.drakel.integration.caremanagement.model.ActualisationRecord;
import se.sundsvall.drakel.integration.lifecareintegrator.LifecareIntegratorIntegration;
import se.sundsvall.drakel.integration.lifecareintegrator.model.ActualisationAttachment;
import se.sundsvall.drakel.service.model.CreatedActualisation;

import static generated.se.sundsvall.caremanagement.Attachment.DocumentTypeEnum.APPLICATION;
import static generated.se.sundsvall.caremanagement.Attachment.DocumentTypeEnum.CASE_DATA;
import static generated.se.sundsvall.caremanagement.Attachment.DocumentTypeEnum.GENERATED;
import static generated.se.sundsvall.caremanagement.FinancialAssistanceData.ApplicationTypeEnum.NEW;
import static generated.se.sundsvall.caremanagement.FinancialAssistanceData.ApplicationTypeEnum.RENEWAL;
import static generated.se.sundsvall.caremanagement.ProcessActivity.SeverityEnum.INFO;
import static generated.se.sundsvall.caremanagement.ProcessActivity.SeverityEnum.WARN;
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
	private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 11, 10, 10, 0, 0, 0, ZoneOffset.UTC);
	private static final byte[] CASE_DATA_PDF = "case".getBytes();
	private static final byte[] MERGED_PDF = "merged".getBytes();

	@Mock
	private CareManagementIntegration careManagementIntegrationMock;

	@Mock
	private LifecareIntegratorIntegration lifecareIntegratorIntegrationMock;

	@Captor
	private ArgumentCaptor<CreateActualisationRequest> requestCaptor;

	@Captor
	private ArgumentCaptor<ActualisationAttachment> attachmentCaptor;

	private ActualisationService actualisationService;

	@BeforeEach
	void setUp() {
		final var properties = new ActualisationProperties(RENEWAL_TYPE, NEW_TYPE, "Den enskilde", "Ekonomiskt bistånd", "Ekonomiskt bistånd", 36, 1000);
		actualisationService = new ActualisationService(careManagementIntegrationMock, lifecareIntegratorIntegrationMock, properties,
			Clock.fixed(Instant.from(NOW), ZoneOffset.UTC));
	}

	@Test
	void anActualisationRecordedOnTheErrandIsAnsweredAndNothingIsCreated() {
		when(careManagementIntegrationMock.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of(
			new Decision().decisionType("PAYMENT").value("APPROVED"),
			new Decision().decisionType("ACTUALISATION").value(" "),
			new Decision().decisionType("ACTUALISATION").value("not an id"),
			new Decision().decisionType("ACTUALISATION").value(" 4711 ")));

		assertThat(createActualisation()).isEqualTo(new CreatedActualisation(4711, false, null, null));
		verifyNoMoreInteractions(careManagementIntegrationMock);
		verifyNoInteractions(lifecareIntegratorIntegrationMock);
	}

	@Test
	void aRenewalIsCreatedWithTheCaseworkerAndItsServiceHandedBack() {
		mockErrandAndProposal(errand(RENEWAL));
		mockCaseworker();
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), requestCaptor.capture())).thenReturn(12345);

		assertThat(createActualisation()).isEqualTo(new CreatedActualisation(12345, true, 7700, "annand01"));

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
		verify(careManagementIntegrationMock).getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID);
		verify(careManagementIntegrationMock).getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID);
		verifyNoMoreInteractions(careManagementIntegrationMock);
		verify(lifecareIntegratorIntegrationMock, never()).addActualisationAttachment(any(), any(), any(), any());
	}

	@Test
	void aNewApplicationTakesItsOwnTypeAndLinksNoExistingCase() {
		mockErrandAndProposal(errand(NEW));
		when(lifecareIntegratorIntegrationMock.getServices(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE.minusMonths(36), INTAKE_DATE)).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), requestCaptor.capture())).thenReturn(12345);

		assertThat(createActualisation()).isEqualTo(new CreatedActualisation(12345, true, null, null));

		assertThat(requestCaptor.getValue()).isEqualTo(new CreateActualisationRequest()
			.partyId(APPLICANT)
			.date(INTAKE_DATE)
			.typeId(2)
			.reasonId(11)
			.fromWhoId(21)
			.organisationId(52)
			.organisationUnitId("200"));
		verify(lifecareIntegratorIntegrationMock, never()).getUsers(any(), any(), anyInt());
	}

	/** The caseworker is best effort: the actualisation is created without one. */
	@Test
	void aFailedCaseworkerLookupCreatesTheActualisationWithoutOne() {
		mockErrandAndProposal(errandWithoutCreated());
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenThrow(new ServerProblem(BAD_GATEWAY, "down"));
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), requestCaptor.capture())).thenReturn(12345);

		assertThat(createActualisation()).isEqualTo(new CreatedActualisation(12345, true, 7700, null));

		assertThat(requestCaptor.getValue().getCaseworkerId()).isNull();
		assertThat(requestCaptor.getValue().getDate()).isEqualTo(APPLICATION_MONTH.atDay(1));
	}

	@Test
	void aCaseworkerWithoutANetworkIdIsAssignedByTheirLifecareId() {
		mockErrandAndProposal(errand(RENEWAL));
		when(lifecareIntegratorIntegrationMock.getServices(MUNICIPALITY_ID, ERRAND_ID, APPLICANT, INTAKE_DATE.minusMonths(36), INTAKE_DATE))
			.thenReturn(List.of(new CaseService().caseworker("Anna Andersson")));
		when(lifecareIntegratorIntegrationMock.getUsers(MUNICIPALITY_ID, ERRAND_ID, 1000)).thenReturn(List.of(new Caseworker().id("4711").fullName("Anna Andersson").networkUserId(" ")));
		when(lifecareIntegratorIntegrationMock.createActualisation(eq(MUNICIPALITY_ID), eq(ERRAND_ID), any())).thenReturn(12345);

		assertThat(createActualisation().assignedUserId()).isEqualTo("4711");
	}

	@Test
	void aProposalWithoutAnyTypeRaisesAnIncidentWithoutCreating() {
		when(careManagementIntegrationMock.getDecisions(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand(RENEWAL));
		when(lifecareIntegratorIntegrationMock.getServices(any(), any(), any(), any(), any())).thenReturn(List.of());
		when(lifecareIntegratorIntegrationMock.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, APPLICANT)).thenReturn(new ActualisationProposal());

		assertThatThrownBy(this::createActualisation)
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Lifecare's actualisation proposal for errand 'errand-id' offers no actualisation type");
		verify(lifecareIntegratorIntegrationMock, never()).createActualisation(any(), any(), any());
	}

	/** The record comes before the archive, so a conflict uploads nothing onto another errand's actualisation. */
	@Test
	void theActualisationIsRecordedThenTheApplicationArchived() {
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand(RENEWAL));
		mockAttachments();

		final var activity = recordActualisation();

		assertThat(activity).isEqualTo(new ProcessActivity("ARCHIVE", NOW).severity(INFO).message("Application archived to Lifecare as EB-1_ansokan.pdf, EB-1_bilagor.pdf."));
		final var inOrder = inOrder(careManagementIntegrationMock, lifecareIntegratorIntegrationMock);
		inOrder.verify(careManagementIntegrationMock).recordActualisation(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new ActualisationRecord(12345, 7700, "annand01"));
		inOrder.verify(lifecareIntegratorIntegrationMock, times(2)).addActualisationAttachment(eq(MUNICIPALITY_ID), eq(ERRAND_ID), eq(12345), attachmentCaptor.capture());
		assertThat(attachmentCaptor.getAllValues()).extracting(ActualisationAttachment::documentType, ActualisationAttachment::senderType, ActualisationAttachment::title,
			ActualisationAttachment::senderName, ActualisationAttachment::fileName, ActualisationAttachment::content)
			.containsExactly(
				tuple("1", "1", "Ansökan ekonomiskt bistånd EB-1", "Draken", "EB-1_ansokan.pdf", CASE_DATA_PDF),
				tuple("1", "1", "Bilagor till ansökan EB-1", "Draken", "EB-1_bilagor.pdf", MERGED_PDF));
	}

	@Test
	void anErrandWithoutApplicationDocumentsArchivesNothing() {
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand(NEW));
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of(new Attachment().documentType(GENERATED).fileName("other.pdf")));

		assertThat(recordActualisation()).isEqualTo(new ProcessActivity("ARCHIVE", NOW).severity(INFO).message("No application documents to archive."));
		verify(lifecareIntegratorIntegrationMock, never()).addActualisationAttachment(any(), any(), any(), any());
	}

	@Test
	void anArchiveThatFailsPartlyIsAnsweredAsAWarning() {
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand(RENEWAL));
		when(careManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of(
			new Attachment().id("case").documentType(CASE_DATA).fileName("EB-1.pdf"),
			new Attachment().id("merged").documentType(GENERATED).fileName("sammanstallning.pdf")));
		when(careManagementIntegrationMock.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "case")).thenReturn(CASE_DATA_PDF);
		when(careManagementIntegrationMock.getAttachmentFile(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "merged")).thenThrow(new ServerProblem(BAD_GATEWAY, "down"));

		assertThat(recordActualisation()).isEqualTo(new ProcessActivity("ARCHIVE", NOW).severity(WARN).message("Archiving the application to Lifecare FAILED: ServerProblem"));
		verify(lifecareIntegratorIntegrationMock).addActualisationAttachment(eq(MUNICIPALITY_ID), eq(ERRAND_ID), eq(12345), any());
	}

	@Test
	void anErrandThatCannotBeReadForTheArchiveIsAnsweredAsAWarning() {
		when(careManagementIntegrationMock.getFinancialAssistance(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenThrow(new ServerProblem(BAD_GATEWAY, "down"));

		assertThat(recordActualisation()).isEqualTo(new ProcessActivity("ARCHIVE", NOW).severity(WARN).message("Archiving the application to Lifecare FAILED: ServerProblem"));
		verifyNoInteractions(lifecareIntegratorIntegrationMock);
	}

	@Test
	void aRefusedRecordRaisesTheIncidentAndArchivesNothing() {
		final var conflict = new NonRetryableException("another errand holds it");
		doThrow(conflict).when(careManagementIntegrationMock).recordActualisation(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, new ActualisationRecord(12345, 7700, "annand01"));

		assertThatThrownBy(this::recordActualisation).isSameAs(conflict);
		verifyNoMoreInteractions(careManagementIntegrationMock);
		verifyNoInteractions(lifecareIntegratorIntegrationMock);
	}

	private CreatedActualisation createActualisation() {
		return actualisationService.createActualisation(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, APPLICANT, APPLICATION_MONTH);
	}

	private ProcessActivity recordActualisation() {
		return actualisationService.recordActualisation(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, 12345, 7700, "annand01");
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
