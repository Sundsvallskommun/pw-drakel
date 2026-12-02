package se.sundsvall.drakel.integration.lifecareintegrator;

import generated.se.sundsvall.lifecareintegrator.Actualisation;
import generated.se.sundsvall.lifecareintegrator.ActualisationProposal;
import generated.se.sundsvall.lifecareintegrator.CaseService;
import generated.se.sundsvall.lifecareintegrator.Caseworker;
import generated.se.sundsvall.lifecareintegrator.CreateActualisationRequest;
import generated.se.sundsvall.lifecareintegrator.CreateResponse;
import generated.se.sundsvall.lifecareintegrator.PagedActualisationResponse;
import generated.se.sundsvall.lifecareintegrator.PagedPaymentResponse;
import generated.se.sundsvall.lifecareintegrator.PagedServiceResponse;
import generated.se.sundsvall.lifecareintegrator.Payment;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.exception.ServerProblem;
import se.sundsvall.dept44.problem.ThrowableProblem;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.lifecareintegrator.model.ActualisationAttachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;

@ExtendWith(MockitoExtension.class)
class LifecareIntegratorIntegrationTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String ERRAND_ID = UUID.randomUUID().toString();
	private static final String PARTY_ID = UUID.randomUUID().toString();
	private static final LocalDate FROM = LocalDate.of(2026, 5, 1);
	private static final LocalDate TO = LocalDate.of(2026, 6, 30);
	// A refusal whose detail names a personal number, which must not reach the incident text.
	private static final ClientProblem REFUSAL_NAMING_A_PERSON = new ClientProblem(BAD_GATEWAY,
		"lifecare-integrator error: {detail=No person 199001012385, status=404 Not Found, title=Not Found}");

	@Mock
	private LifecareIntegratorClient lifecareIntegratorClientMock;

	@Captor
	private ArgumentCaptor<MultipartFile> fileCaptor;

	@InjectMocks
	private LifecareIntegratorIntegration lifecareIntegratorIntegration;

	@Test
	void getPaymentsAnswersThePaymentsOfTheFirstPage() {
		final var payment = new Payment().id(1);
		when(lifecareIntegratorClientMock.getPayments(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO)).thenReturn(ResponseEntity.ok(new PagedPaymentResponse().payments(List.of(payment))));

		assertThat(lifecareIntegratorIntegration.getPayments(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO)).containsExactly(payment);
	}

	@Test
	void getPaymentsWithoutContentIsAGatewayFaultToBeRetried() {
		when(lifecareIntegratorClientMock.getPayments(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getPayments(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY))
			.hasMessageContaining("Lifecare payments for errand '%s' came back without content".formatted(ERRAND_ID));
	}

	/** A retry would get the same answer, and the integrator's text stays out of the incident. */
	@Test
	void getPaymentsRaisesAnIncidentWhenTheIntegratorRefusesIt() {
		when(lifecareIntegratorClientMock.getPayments(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getPayments(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Lifecare integrator refused the read of payments for errand '%s': ClientProblem 502 from lifecare-integrator (remote 404 Not Found)".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385")
			.hasCause(REFUSAL_NAMING_A_PERSON);
	}

	@Test
	void getPaymentsLetsAServerErrorThroughToBeRetried() {
		final var serverError = new ServerProblem(BAD_GATEWAY, "lifecare-integrator error: {status=503 Service Unavailable, title=Service Unavailable}");
		when(lifecareIntegratorClientMock.getPayments(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO)).thenThrow(serverError);

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getPayments(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO))
			.isSameAs(serverError);
	}

	@Test
	void getServicesAnswersTheServicesOfTheFirstPage() {
		final var service = new CaseService().id(7700);
		when(lifecareIntegratorClientMock.getServices(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO)).thenReturn(ResponseEntity.ok(new PagedServiceResponse().services(List.of(service))));

		assertThat(lifecareIntegratorIntegration.getServices(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO)).containsExactly(service);
	}

	@Test
	void getServicesWithoutContentIsAGatewayFaultToBeRetried() {
		when(lifecareIntegratorClientMock.getServices(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getServices(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void getServicesRaisesAnIncidentWhenTheIntegratorRefusesIt() {
		when(lifecareIntegratorClientMock.getServices(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getServices(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Lifecare integrator refused the read of services for errand '%s'".formatted(ERRAND_ID))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void getUsersAnswersTheUsers() {
		final var user = new Caseworker().id("4711");
		when(lifecareIntegratorClientMock.getUsers(ERRAND_ID, MUNICIPALITY_ID, 1000)).thenReturn(ResponseEntity.ok(List.of(user)));

		assertThat(lifecareIntegratorIntegration.getUsers(MUNICIPALITY_ID, ERRAND_ID, 1000)).containsExactly(user);
	}

	@Test
	void getUsersWithoutContentIsAGatewayFaultToBeRetried() {
		when(lifecareIntegratorClientMock.getUsers(ERRAND_ID, MUNICIPALITY_ID, 1000)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getUsers(MUNICIPALITY_ID, ERRAND_ID, 1000))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void getUsersRaisesAnIncidentWhenTheIntegratorRefusesIt() {
		when(lifecareIntegratorClientMock.getUsers(ERRAND_ID, MUNICIPALITY_ID, 1000)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getUsers(MUNICIPALITY_ID, ERRAND_ID, 1000))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Lifecare integrator refused the read of users for errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void getActualisationsAnswersTheActualisationsOfTheFirstPage() {
		final var actualisation = new Actualisation().id(12345);
		when(lifecareIntegratorClientMock.getActualisations(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO))
			.thenReturn(ResponseEntity.ok(new PagedActualisationResponse().actualisations(List.of(actualisation))));

		assertThat(lifecareIntegratorIntegration.getActualisations(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO)).containsExactly(actualisation);
	}

	@Test
	void getActualisationsWithoutContentIsAGatewayFaultToBeRetried() {
		when(lifecareIntegratorClientMock.getActualisations(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getActualisations(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void getActualisationsRaisesAnIncidentWhenTheIntegratorRefusesIt() {
		when(lifecareIntegratorClientMock.getActualisations(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID, FROM, TO)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getActualisations(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID, FROM, TO))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Lifecare integrator refused the read of actualisations for errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void getActualisationProposalAnswersTheProposal() {
		final var proposal = new ActualisationProposal();
		when(lifecareIntegratorClientMock.getActualisationProposal(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID)).thenReturn(ResponseEntity.ok(proposal));

		assertThat(lifecareIntegratorIntegration.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID)).isSameAs(proposal);
	}

	@Test
	void getActualisationProposalWithoutContentIsAGatewayFaultToBeRetried() {
		when(lifecareIntegratorClientMock.getActualisationProposal(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID)).thenReturn(ResponseEntity.ok().build());

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	@Test
	void getActualisationProposalRaisesAnIncidentWhenTheIntegratorRefusesIt() {
		when(lifecareIntegratorClientMock.getActualisationProposal(ERRAND_ID, MUNICIPALITY_ID, PARTY_ID)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> lifecareIntegratorIntegration.getActualisationProposal(MUNICIPALITY_ID, ERRAND_ID, PARTY_ID))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Lifecare integrator refused the actualisation proposal for errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void createActualisationAnswersTheCreatedId() {
		final var request = new CreateActualisationRequest().partyId(PARTY_ID);
		when(lifecareIntegratorClientMock.createActualisation(ERRAND_ID, MUNICIPALITY_ID, request)).thenReturn(ResponseEntity.ok(new CreateResponse().id(12345)));

		assertThat(lifecareIntegratorIntegration.createActualisation(MUNICIPALITY_ID, ERRAND_ID, request)).isEqualTo(12345);
	}

	@Test
	void createActualisationWithoutAnIdIsAGatewayFaultToBeRetried() {
		final var request = new CreateActualisationRequest().partyId(PARTY_ID);
		when(lifecareIntegratorClientMock.createActualisation(ERRAND_ID, MUNICIPALITY_ID, request)).thenReturn(ResponseEntity.ok(new CreateResponse()));

		assertThatThrownBy(() -> lifecareIntegratorIntegration.createActualisation(MUNICIPALITY_ID, ERRAND_ID, request))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY))
			.hasMessageContaining("came back without an id");
	}

	@Test
	void createActualisationRaisesAnIncidentWhenTheIntegratorRefusesIt() {
		final var request = new CreateActualisationRequest().partyId(PARTY_ID);
		when(lifecareIntegratorClientMock.createActualisation(ERRAND_ID, MUNICIPALITY_ID, request)).thenThrow(REFUSAL_NAMING_A_PERSON);

		assertThatThrownBy(() -> lifecareIntegratorIntegration.createActualisation(MUNICIPALITY_ID, ERRAND_ID, request))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Lifecare integrator refused the actualisation for errand '%s'".formatted(ERRAND_ID));
	}

	@Test
	void addActualisationAttachmentSendsTheDocumentAsAPdfPart() {
		final var content = "pdf".getBytes();

		lifecareIntegratorIntegration.addActualisationAttachment(MUNICIPALITY_ID, ERRAND_ID, 12345,
			new ActualisationAttachment("1", "1", "Ansökan ekonomiskt bistånd EB-1", "Draken", "EB-1_ansokan.pdf", content));

		verify(lifecareIntegratorClientMock).addActualisationAttachment(eq(ERRAND_ID), eq(MUNICIPALITY_ID), eq(12345), eq("1"), eq("1"), eq("Ansökan ekonomiskt bistånd EB-1"),
			eq("Draken"), fileCaptor.capture());
		assertThat(fileCaptor.getValue().getName()).isEqualTo("file");
		assertThat(fileCaptor.getValue().getOriginalFilename()).isEqualTo("EB-1_ansokan.pdf");
		assertThat(fileCaptor.getValue().getContentType()).isEqualTo("application/pdf");
		assertThat(fileCaptor.getValue().getSize()).isEqualTo(content.length);
	}

	@Test
	void addActualisationAttachmentRaisesAnIncidentWhenTheIntegratorRefusesIt() {
		when(lifecareIntegratorClientMock.addActualisationAttachment(eq(ERRAND_ID), eq(MUNICIPALITY_ID), eq(12345), eq("1"), eq("1"), eq("title"), eq("Draken"), any()))
			.thenThrow(REFUSAL_NAMING_A_PERSON);
		final var attachment = new ActualisationAttachment("1", "1", "title", "Draken", "file.pdf", new byte[0]);

		assertThatThrownBy(() -> lifecareIntegratorIntegration.addActualisationAttachment(MUNICIPALITY_ID, ERRAND_ID, 12345, attachment))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Lifecare integrator refused the attachment on actualisation 12345 of errand '%s'".formatted(ERRAND_ID));
	}
}
