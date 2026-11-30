package se.sundsvall.drakel.integration.financialaid;

import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class FinancialAidIntegration {

	private final FinancialAidClient financialAidClient;

	FinancialAidIntegration(final FinancialAidClient financialAidClient) {
		this.financialAidClient = financialAidClient;
	}

	/**
	 * The person's SSBTEK basis over the period. A household member without a personal number is no basis at all, not an
	 * empty read, so the rules do not count them as answered.
	 */
	public Map<String, Map<String, Object>> getFinancialAidBasis(final String municipalityId, final String personalNumber, final String fromDate, final String toDate) {
		if (!StringUtils.hasText(personalNumber)) {
			return Map.of();
		}
		return Optional.ofNullable(financialAidClient.getFinancialAidBasis(municipalityId, personalNumber, fromDate, toDate)).orElseGet(Map::of);
	}
}
