package se.sundsvall.drakel.integration.financialaid;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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

	@Test
	void getFinancialAidBasisAnswersAnEmptyBasisWhenFinancialAidAnswersNothing() {
		when(financialAidClientMock.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", "2026-09-01", "2026-11-30")).thenReturn(null);

		assertThat(financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", "2026-09-01", "2026-11-30")).isEmpty();
	}

	/** A household member without a personal number is not read, so they are no basis rather than an empty answer. */
	@ParameterizedTest
	@NullAndEmptySource
	void getFinancialAidBasisReadsNothingWithoutAPersonalNumber(final String personalNumber) {
		assertThat(financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, personalNumber, "2026-09-01", "2026-11-30")).isEmpty();
		verifyNoInteractions(financialAidClientMock);
	}
}
