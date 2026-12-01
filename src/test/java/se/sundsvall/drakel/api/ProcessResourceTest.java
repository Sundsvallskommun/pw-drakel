package se.sundsvall.drakel.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import se.sundsvall.drakel.Application;
import se.sundsvall.drakel.api.model.ErrandEvent;
import se.sundsvall.drakel.service.ProcessService;

import static java.util.UUID.randomUUID;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static se.sundsvall.drakel.api.model.ErrandEvent.EventType.UPDATE;

@AutoConfigureWebTestClient
@SpringBootTest(classes = Application.class, webEnvironment = RANDOM_PORT)
@ActiveProfiles("junit")
class ProcessResourceTest {

	static final String PATH = "/2281/FINANCIAL_ASSISTANCE/process/errand-events";

	@MockitoBean
	private ProcessService processServiceMock;

	@Autowired
	private WebTestClient webTestClient;

	@Test
	void handleErrandEvent() {

		// Arrange
		final var errandId = randomUUID().toString();
		final var errandEvent = new ErrandEvent();
		errandEvent.setEventId(randomUUID().toString());
		errandEvent.setEventType(UPDATE);
		errandEvent.setEventSubType("ERRAND");
		errandEvent.setErrandId(errandId);
		errandEvent.setProcessKey("rakel-ekonomiskt-bistand");
		errandEvent.setStartAllowed(false);

		// Act
		webTestClient.post().uri(PATH)
			.bodyValue(errandEvent)
			.exchange()
			.expectStatus().isAccepted()
			.expectBody().isEmpty();

		// Assert
		verify(processServiceMock).handleErrandEvent("2281", "FINANCIAL_ASSISTANCE", errandEvent);
		verifyNoMoreInteractions(processServiceMock);
	}

	/**
	 * Omitting the permission is valid and reads as false: a publisher that omits it should leave the errand waiting to
	 * be started by hand, not produce a delivery that keeps being retried.
	 */
	@Test
	void acceptsAnEventWithoutTheStartPermission() {
		final var errandId = randomUUID().toString();

		webTestClient.post().uri(PATH)
			.contentType(APPLICATION_JSON)
			.bodyValue("""
				{ "eventId": "%s", "eventType": "UPDATE", "errandId": "%s" }
				""".formatted(randomUUID(), errandId))
			.exchange()
			.expectStatus().isAccepted();

		verify(processServiceMock).handleErrandEvent(eq("2281"), eq("FINANCIAL_ASSISTANCE"), argThat(event -> errandId.equals(event.getErrandId()) && !event.isStartAllowed()));
	}
}
