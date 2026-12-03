package se.sundsvall.drakel.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import se.sundsvall.dept44.problem.violations.ConstraintViolationProblem;
import se.sundsvall.dept44.problem.violations.Violation;
import se.sundsvall.drakel.Application;
import se.sundsvall.drakel.api.model.ErrandEvent;
import se.sundsvall.drakel.api.model.StartVariables;
import se.sundsvall.drakel.service.ProcessService;

import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@AutoConfigureWebTestClient
@SpringBootTest(classes = Application.class, webEnvironment = RANDOM_PORT)
@ActiveProfiles("junit")
class ProcessResourceFailuresTest {

	@MockitoBean
	private ProcessService processServiceMock;

	@Autowired
	private WebTestClient webTestClient;

	private static ErrandEvent createValidEvent() {
		final var errandEvent = new ErrandEvent();
		errandEvent.setEventId(randomUUID().toString());
		errandEvent.setEventType("UPDATE");
		errandEvent.setErrandId(randomUUID().toString());
		errandEvent.setStartAllowed(false);
		return errandEvent;
	}

	private ConstraintViolationProblem postExpectingBadRequest(final String path, final ErrandEvent errandEvent) {
		return webTestClient.post().uri(path)
			.bodyValue(errandEvent)
			.exchange()
			.expectStatus().isBadRequest()
			.expectBody(ConstraintViolationProblem.class)
			.returnResult()
			.getResponseBody();
	}

	/** The errand id is care-management's errand identifier, a UUID string - not a numeric case number. */
	@Test
	void errandIdIsNotUUID() {

		// Arrange
		final var errandEvent = createValidEvent();
		errandEvent.setErrandId("invalid");

		// Act
		final var response = postExpectingBadRequest("/2281/FINANCIAL_ASSISTANCE/process/errand-events", errandEvent);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getTitle()).isEqualTo("Constraint Violation");
		assertThat(response.getStatus()).isEqualTo(BAD_REQUEST);
		assertThat(response.getViolations())
			.extracting(Violation::field, Violation::message)
			.containsExactly(tuple("errandId", "not a valid UUID"));
		verifyNoInteractions(processServiceMock);
	}

	@Test
	void eventIdIsMissing() {

		// Arrange
		final var errandEvent = createValidEvent();
		errandEvent.setEventId(null);

		// Act
		final var response = postExpectingBadRequest("/2281/FINANCIAL_ASSISTANCE/process/errand-events", errandEvent);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getViolations())
			.extracting(Violation::field)
			.containsExactly("eventId");
		verifyNoInteractions(processServiceMock);
	}

	@Test
	void eventTypeIsMissing() {

		// Arrange
		final var errandEvent = createValidEvent();
		errandEvent.setEventType(null);

		// Act
		final var response = postExpectingBadRequest("/2281/FINANCIAL_ASSISTANCE/process/errand-events", errandEvent);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getViolations())
			.extracting(Violation::field)
			.containsExactly("eventType");
		verifyNoInteractions(processServiceMock);
	}

	@Test
	void eventTypeIsUnknown() {

		// Arrange
		final var errandEvent = createValidEvent();
		errandEvent.setEventType("RENAME");

		// Act
		final var response = postExpectingBadRequest("/2281/FINANCIAL_ASSISTANCE/process/errand-events", errandEvent);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getViolations())
			.extracting(Violation::field, Violation::message)
			.containsExactly(tuple("eventType", "must be one of: [CREATE, UPDATE, DELETE]"));
		verifyNoInteractions(processServiceMock);
	}

	@Test
	void decisionIsUnknown() {

		// Arrange
		final var errandEvent = createValidEvent()
			.withEventSubType("DECISION")
			.withDecision("MAYBE");

		// Act
		final var response = postExpectingBadRequest("/2281/FINANCIAL_ASSISTANCE/process/errand-events", errandEvent);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getViolations())
			.extracting(Violation::field, Violation::message)
			.containsExactly(tuple("decision", "must be one of: [APPROVED, REJECTED]"));
		verifyNoInteractions(processServiceMock);
	}

	@Test
	void invalidMunicipalityId() {

		// Act
		final var response = postExpectingBadRequest("/invalid/FINANCIAL_ASSISTANCE/process/errand-events", createValidEvent());

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getTitle()).isEqualTo("Constraint Violation");
		assertThat(response.getStatus()).isEqualTo(BAD_REQUEST);
		assertThat(response.getViolations())
			.extracting(Violation::field, Violation::message)
			.containsExactly(tuple("handleErrandEvent.municipalityId", "not a valid municipality ID"));
		verifyNoInteractions(processServiceMock);
	}

	@Test
	void invalidNamespace() {

		// Act
		final var response = postExpectingBadRequest("/2281/SBK.FA/process/errand-events", createValidEvent());

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getTitle()).isEqualTo("Constraint Violation");
		assertThat(response.getStatus()).isEqualTo(BAD_REQUEST);
		assertThat(response.getViolations())
			.extracting(Violation::field, Violation::message)
			.containsExactly(tuple("handleErrandEvent.namespace", "not a valid namespace. Must be 2-32 characters and can only contain A-Z, a-z, 0-9, - and _"));
		verifyNoInteractions(processServiceMock);
	}

	@Test
	void startVariablesAreValidated() {

		// Arrange
		final var errandEvent = createValidEvent()
			.withStartVariables(StartVariables.create()
				.withApplicant("not-a-party-id")
				.withApplicationMonth("2026-13"));

		// Act
		final var response = postExpectingBadRequest("/2281/FINANCIAL_ASSISTANCE/process/errand-events", errandEvent);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getViolations())
			.extracting(Violation::field)
			.containsExactlyInAnyOrder("startVariables.applicant", "startVariables.applicationMonth");
		verifyNoInteractions(processServiceMock);
	}
}
