package se.sundsvall.drakel.integration.financialaid;

import generated.se.sundsvall.financialaid.FinancialAidResponse;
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
import se.sundsvall.dept44.exception.ServerProblem;
import se.sundsvall.dept44.problem.ThrowableProblem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
		final FinancialAidResponse basis = new FinancialAidResponse().fk(Map.of("svar", "ok"));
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

	/**
	 * A client error answers the request this service sent, so a retry gets it again and the step raises an incident at
	 * once.
	 */
	@ParameterizedTest
	@EnumSource(value = HttpStatus.class, names = {
		"BAD_REQUEST", "UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND"
	})
	void getFinancialAidBasisRaisesAnIncidentForAClientError(final HttpStatus status) {
		when(financialAidClientMock.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30)))
			.thenThrow(new ClientProblem(BAD_GATEWAY, "financial-aid error: {detail=personalNumber: 199001012385, status=%s %s, title=%s}"
				.formatted(status.value(), status.getReasonPhrase(), status.getReasonPhrase())));

		assertThatThrownBy(() -> financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30)))
			.isInstanceOf(NonRetryableException.class)
			.hasMessageStartingWith("Financial aid refused the SSBTEK read: ClientProblem")
			.hasMessageContaining("(remote %s %s)".formatted(status.value(), status.getReasonPhrase()))
			.hasMessageNotContaining("199001012385");
	}

	/** A server error may pass, so it is retried. */
	@Test
	void getFinancialAidBasisLetsAServerErrorThrough() {
		final var serverError = new ServerProblem(BAD_GATEWAY, "financial-aid error");
		when(financialAidClientMock.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30))).thenThrow(serverError);

		assertThatThrownBy(() -> financialAidIntegration.getFinancialAidBasis(MUNICIPALITY_ID, "199001012385", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30))).isSameAs(serverError);
	}
}
