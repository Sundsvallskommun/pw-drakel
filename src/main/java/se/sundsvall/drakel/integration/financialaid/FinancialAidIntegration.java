package se.sundsvall.drakel.integration.financialaid;

import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import se.sundsvall.dept44.problem.Problem;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;

@Component
public class FinancialAidIntegration {

	private final FinancialAidClient financialAidClient;

	FinancialAidIntegration(final FinancialAidClient financialAidClient) {
		this.financialAidClient = financialAidClient;
	}

	/**
	 * The person's SSBTEK basis over the period. A household member without a personal number is not read: the basis is
	 * empty, so the rules find no incomes and no answers for them. An answer without content is a fault to retry, not a
	 * person without incomes.
	 */
	public Map<String, Map<String, Object>> getFinancialAidBasis(final String municipalityId, final String personalNumber, final String fromDate, final String toDate) {
		if (!StringUtils.hasText(personalNumber)) {
			return Map.of();
		}
		return Optional.ofNullable(financialAidClient.getFinancialAidBasis(municipalityId, personalNumber, fromDate, toDate))
			.orElseThrow(() -> Problem.valueOf(BAD_GATEWAY, "The SSBTEK basis came back without content"));
	}
}
