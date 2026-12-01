package se.sundsvall.drakel.integration.operaton.mapper;

import generated.se.sundsvall.operaton.StartProcessInstanceDto;
import generated.se.sundsvall.operaton.VariableValueDto;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import se.sundsvall.dept44.requestid.RequestId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mockStatic;

class OperatonMapperTest {

	@Test
	void toStartProcessInstanceDtoSendsTheErrandTheRequestAndTheStartVariablesAsStrings() {
		final var errandId = UUID.randomUUID().toString();
		final var requestId = UUID.randomUUID().toString();

		final StartProcessInstanceDto result;
		try (MockedStatic<RequestId> requestIdMock = mockStatic(RequestId.class)) {
			requestIdMock.when(RequestId::get).thenReturn(requestId);
			result = OperatonMapper.toStartProcessInstanceDto("2281", "FINANCIAL_ASSISTANCE", errandId, Map.of("applicant", "party-id", "applicationMonth", "2026-12"));
		}

		assertThat(result.getBusinessKey()).isEqualTo(errandId);
		assertThat(result.getVariables())
			.hasSize(6)
			.extractingByKeys("municipalityId", "namespace", "errandId", "requestId", "applicant", "applicationMonth")
			.extracting(VariableValueDto::getType, VariableValueDto::getValue)
			.containsExactly(
				tuple("String", "2281"),
				tuple("String", "FINANCIAL_ASSISTANCE"),
				tuple("String", errandId),
				tuple("String", requestId),
				tuple("String", "party-id"),
				tuple("String", "2026-12"));
	}

	/** The renewal reads the co-applicant with getVariable, which answers null for a variable never set. */
	@Test
	void toStartProcessInstanceDtoLeavesAStartVariableWithoutValueOut() {
		final var startVariables = new HashMap<String, String>();
		startVariables.put("coApplicant", null);

		assertThat(OperatonMapper.toStartProcessInstanceDto("2281", "FINANCIAL_ASSISTANCE", "errand-id", startVariables).getVariables())
			.doesNotContainKey("coApplicant");
	}

	@Test
	void toCorrelationMessageDtoCorrelatesInTenantDrakelOnTheErrand() {
		final var result = OperatonMapper.toCorrelationMessageDto("PaymentDecisionReceived", "errand-id", Map.of("paymentDecision", "APPROVED"));

		assertThat(result.getMessageName()).isEqualTo("PaymentDecisionReceived");
		assertThat(result.getBusinessKey()).isEqualTo("errand-id");
		assertThat(result.getTenantId()).isEqualTo("DRAKEL");
		assertThat(result.getProcessVariables()).isEqualTo(Map.of("paymentDecision", new VariableValueDto().type("String").value("APPROVED")));
		assertThat(result.getResultEnabled()).isTrue();
		// Correlating to more than one execution would fan the message out across parallel branches instead of failing
		assertThat(result.getAll()).isFalse();
	}

	@Test
	void toCorrelationMessageDtoWithdrawsEveryProcessOfTheErrand() {
		assertThat(OperatonMapper.toCorrelationMessageDto("ErrandWithdrawn", "errand-id", Map.of()).getAll()).isTrue();
	}
}
