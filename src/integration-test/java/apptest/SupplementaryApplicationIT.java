package apptest;

import generated.se.sundsvall.operaton.HistoricActivityInstanceDto;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import se.sundsvall.dept44.test.annotation.wiremock.WireMockAppTestSuite;
import se.sundsvall.drakel.Application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static se.sundsvall.drakel.service.model.ProcessType.SUPPLEMENTARY_APPLICATION;

@DirtiesContext
@WireMockAppTestSuite(files = "classpath:/SupplementaryApplicationIT/", classes = Application.class, sharedContext = false)
class SupplementaryApplicationIT extends AbstractOperatonAppTest {

	private static final String ERRAND_ID = "3b9d6f12-7ea4-4059-88a3-1d2e4f0c5b78";

	@Test
	void test001_supplementaryApplicationWithoutDeviation() {
		final var processInstanceId = startProcess(ERRAND_ID, SUPPLEMENTARY_APPLICATION.getKey());

		sendDecision(ERRAND_ID, processInstanceId, "APPROVED");

		awaitProcessCompleted(processInstanceId);

		verifyAllStubs();

		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityName, HistoricActivityInstanceDto::getActivityId)
			.containsExactlyInAnyOrder(
				tuple("Application received", "start"),
				tuple("Status: Under review", "set_status_under_beredning"),
				tuple("Create actualisation", "create_actualisation"),
				tuple("Actualisation created?", "gateway_actualisation_created"),
				tuple("Record actualisation and archive application", "record_actualisation"),
				tuple("Status: Awaiting decision", "set_status_vantar_beslut"),
				tuple("Caseworker decision", "handlaggare_decision"),
				tuple("Decision?", "gateway_beslut"),
				tuple("Status: Approved", "set_status_beviljad"),
				tuple("Read the payment status", "check_payment_status"),
				tuple("Payment made?", "gateway_effektuerad"),
				tuple("Status: Paid", "set_status_utbetald"),
				tuple("Close errand", "close_errand"),
				tuple("Closed", "end_avslutad"));
	}
}
