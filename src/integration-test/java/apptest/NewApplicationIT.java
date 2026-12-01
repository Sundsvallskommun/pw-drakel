package apptest;

import generated.se.sundsvall.operaton.HistoricActivityInstanceDto;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import se.sundsvall.dept44.test.annotation.wiremock.WireMockAppTestSuite;
import se.sundsvall.drakel.Application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static se.sundsvall.drakel.api.model.ErrandEvent.Decision.APPROVED;
import static se.sundsvall.drakel.service.model.ProcessType.NEW_APPLICATION;

@DirtiesContext
@WireMockAppTestSuite(files = "classpath:/NewApplicationIT/", classes = Application.class, sharedContext = false)
class NewApplicationIT extends AbstractOperatonAppTest {

	private static final String ERRAND_ID = "2a8c5e01-6d93-4f48-b7f2-0c1d3e9b4a67";

	@Test
	void test001_newApplicationWithoutDeviation() {
		final var processInstanceId = startProcess(ERRAND_ID, NEW_APPLICATION.getKey());

		sendDecision(ERRAND_ID, processInstanceId, APPROVED);

		awaitProcessCompleted(processInstanceId);

		verifyAllStubs();

		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityName, HistoricActivityInstanceDto::getActivityId)
			.containsExactlyInAnyOrder(
				tuple("Ansökan inkommen", "start"),
				tuple("Status: Under beredning", "set_status_under_beredning"),
				tuple("Aktualisera & arkivera ansökan", "create_actualisation"),
				tuple("Status: Väntar på beslut", "set_status_vantar_beslut"),
				tuple("Handläggarbeslut", "handlaggare_decision"),
				tuple("Beslut?", "gateway_beslut"),
				tuple("Status: Beviljad", "set_status_beviljad"),
				tuple("Läs av utbetalningsstatus", "check_payment_status"),
				tuple("Utbetalning effektuerad?", "gateway_effektuerad"),
				tuple("Status: Utbetald", "set_status_utbetald"),
				tuple("Avsluta ärende", "close_errand"),
				tuple("Avslutad", "end_avslutad"));
	}
}
