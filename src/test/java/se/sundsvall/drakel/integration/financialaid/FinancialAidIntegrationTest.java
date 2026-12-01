package se.sundsvall.drakel.integration.financialaid;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.problem.ThrowableProblem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;

@ExtendWith(MockitoExtension.class)
class FinancialAidIntegrationTest {

	private static final String MUNICIPALITY_ID = "2281";

	@Mock
	private FinancialAidClient financialAidClientMock;

	@InjectMocks
	private FinancialAidIntegration financialAidIntegration;

	@Test
	void getFinancialAidBasisAnswersTheBasisOfThePerson() {
		final Map<String, Map<String, Object>> basis = Map.of("fk", Map.of("svar", "ok"));
		when(financialAidClientMock.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", "2026-09-01", "2026-11-30")).thenReturn(basis);

		assertThat(financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", "2026-09-01", "2026-11-30")).isSameAs(basis);
	}

	/** A broken answer must not read as a person without incomes. */
	@Test
	void getFinancialAidBasisWithoutContentIsAGatewayFaultToBeRetried() {
		when(financialAidClientMock.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", "2026-09-01", "2026-11-30")).thenReturn(null);

		assertThatThrownBy(() -> financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", "2026-09-01", "2026-11-30"))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	/** A household member without a personal number is not read: their basis is empty. */
	@ParameterizedTest
	@NullAndEmptySource
	void getFinancialAidBasisReadsNothingWithoutAPersonalNumber(final String personalNumber) {
		assertThat(financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, personalNumber, "2026-09-01", "2026-11-30")).isEmpty();
		verifyNoInteractions(financialAidClientMock);
	}
}
