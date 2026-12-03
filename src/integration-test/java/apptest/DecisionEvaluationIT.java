package apptest;

import feign.form.FormData;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.annotation.DirtiesContext;
import se.sundsvall.dept44.test.annotation.wiremock.WireMockAppTestSuite;
import se.sundsvall.drakel.Application;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.Constants.TENANT_ID_DRAKEL;

/** Amounts are sent as doubles, and still reach a decision exactly to the öre. */
@DirtiesContext
@WireMockAppTestSuite(files = "classpath:/DecisionEvaluationIT/", classes = Application.class, sharedContext = false)
class DecisionEvaluationIT extends AbstractOperatonAppTest {

	private static final String DECISION_FILE = "decision-evaluation-it.dmn";
	private static final String DECISION_KEY = "decision-evaluation-it";
	private static final String DECISION_DEPLOYMENT_NAME = "DecisionEvaluationIT";

	@Autowired
	private OperatonIntegration operatonIntegration;

	@Test
	void test001_amountsReachTheDecisionExactlyToTheOre() throws IOException {
		deployDecision();

		assertThat(evaluate("855.09")).containsExactly(Map.of("regel", "UNDER_GRANSEN"));
		assertThat(evaluate("855.10")).containsExactly(Map.of("regel", "UPP_TILL_GRANSEN"));
		assertThat(evaluate("855.11")).containsExactly(Map.of("regel", "OVER_GRANSEN"));
	}

	private List<Map<String, Object>> evaluate(final String amount) {
		return operatonIntegration.evaluateDecision(DECISION_KEY, Map.of("belopp", new BigDecimal(amount)));
	}

	private void deployDecision() throws IOException {
		final var content = new ClassPathResource("DecisionEvaluationIT/" + DECISION_FILE).getContentAsByteArray();
		operatonClient.deploy(TENANT_ID_DRAKEL, DECISION_FILE, true, true, DECISION_DEPLOYMENT_NAME, null,
			new FormData("application/octet-stream", DECISION_FILE, content));
	}
}
