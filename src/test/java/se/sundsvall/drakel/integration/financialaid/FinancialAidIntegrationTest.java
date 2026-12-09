package se.sundsvall.drakel.integration.financialaid;

import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.problem.ThrowableProblem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.NOT_FOUND;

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
		when(financialAidClientMock.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30))).thenReturn(basis);

		assertThat(financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30))).isSameAs(basis);
	}

	/** A broken answer must not read as a person without incomes. */
	@Test
	void getFinancialAidBasisWithoutContentIsAGatewayFaultToBeRetried() {
		when(financialAidClientMock.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30))).thenReturn(null);

		assertThatThrownBy(() -> financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30)))
			.isInstanceOfSatisfying(ThrowableProblem.class, problem -> assertThat(problem.getStatus()).isEqualTo(BAD_GATEWAY));
	}

	/** A refused access is a configuration fault, so the step raises an incident at once. */
	@ParameterizedTest
	@EnumSource(value = HttpStatus.class, names = {
		"UNAUTHORIZED", "FORBIDDEN"
	})
	void getFinancialAidBasisRaisesAnIncidentForARefusedAccess(final HttpStatus status) {
		when(financialAidClientMock.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30)))
			.thenThrow(new ClientProblem(status, "financial-aid error: {status=%s}".formatted(status)));

		assertThatThrownBy(() -> financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30)))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Financial aid refused this service access to SSBTEK: ClientProblem %s".formatted(status.value()))
			.hasMessageNotContaining("199001012385");
	}

	@Test
	void getFinancialAidBasisLetsAnyOtherClientErrorThrough() {
		final var notFound = new ClientProblem(NOT_FOUND, "financial-aid error");
		when(financialAidClientMock.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30))).thenThrow(notFound);

		assertThatThrownBy(() -> financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30))).isSameAs(notFound);
	}
}
