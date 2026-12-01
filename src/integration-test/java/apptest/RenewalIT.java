package apptest;

import generated.se.sundsvall.operaton.HistoricActivityInstanceDto;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import se.sundsvall.dept44.test.annotation.wiremock.WireMockAppTestSuite;
import se.sundsvall.drakel.Application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static se.sundsvall.drakel.api.model.ErrandEvent.Decision.APPROVED;
import static se.sundsvall.drakel.service.model.ProcessType.RENEWAL;

@DirtiesContext
@WireMockAppTestSuite(files = "classpath:/RenewalIT/", classes = Application.class, sharedContext = false)
class RenewalIT extends AbstractOperatonAppTest {

	private static final String ERRAND_ID = "1e7d4b90-5c82-4f37-a6e1-9b0c2d8a3f56";

	@Test
	void test001_renewalWithoutDeviation() {
		final var processInstanceId = startProcess(ERRAND_ID, RENEWAL.getKey());

		sendDecision(ERRAND_ID, processInstanceId, APPROVED);

		awaitProcessCompleted(processInstanceId);

		verifyAllStubs();

		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityName, HistoricActivityInstanceDto::getActivityId)
			.containsExactlyInAnyOrder(
				tuple("Ansökan inkommen", "start"),
				tuple("Status: Under beredning", "set_status_under_beredning"),
				tuple("Aktualisera & arkivera ansökan", "create_actualisation"),
				tuple("Bered inkomstunderlag (SSBTEK + regelverk + normberäkning)", "bered_inkomstunderlag"),
				tuple("Vänta på beslut / nästa dag", "wait_loop"),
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
