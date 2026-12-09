package se.sundsvall.drakel.integration.financialaid;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.drakel.exception.NonRetryableException;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;
import static se.sundsvall.drakel.util.FailureDescription.toIncidentText;

@Component
public class FinancialAidIntegration {

	private final FinancialAidClient financialAidClient;

	FinancialAidIntegration(final FinancialAidClient financialAidClient) {
		this.financialAidClient = financialAidClient;
	}

	/**
	 * The person's SSBTEK basis over the period. An answer without content is a fault to retry, not a person without
	 * incomes. A refused access is this service's configuration, which no retry fixes.
	 */
	public Map<String, Map<String, Object>> getFinancialAidBasis(final String municipalityId, final String personalNumber, final LocalDate fromDate, final LocalDate toDate) {
		try {
			return Optional.ofNullable(financialAidClient.getFinancialAidBasis(municipalityId, personalNumber, fromDate, toDate))
				.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "The SSBTEK basis came back without content"));
		} catch (final ClientProblem e) {
			if (UNAUTHORIZED.equals(e.getStatus()) || FORBIDDEN.equals(e.getStatus())) {
				throw new NonRetryableException("Financial aid refused this service access to SSBTEK: %s".formatted(toIncidentText(e)), e);
			}
			throw e;
		}
	}
}
