package se.sundsvall.drakel.integration.financialaid;

import generated.se.sundsvall.financialaid.FinancialAidResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.time.LocalDate;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import se.sundsvall.drakel.integration.financialaid.configuration.FinancialAidConfiguration;

import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static se.sundsvall.drakel.integration.financialaid.configuration.FinancialAidConfiguration.CLIENT_ID;

@FeignClient(name = CLIENT_ID, url = "${integration.financial-aid.url}", configuration = FinancialAidConfiguration.class)
@CircuitBreaker(name = CLIENT_ID)
public interface FinancialAidClient {

	/**
	 * The SSBTEK answer for the person over the period: one entry per agency in the agency's own shape, and each agency's
	 * status, which tells an agency that could not answer from one with nothing to report.
	 */
	@GetMapping(path = "/{municipalityId}/financial-aid", produces = APPLICATION_JSON_VALUE)
	FinancialAidResponse getFinancialAidBasis(
		@PathVariable String municipalityId,
		@RequestParam("personalNumber") String personalNumber,
		@RequestParam("fromDate") @DateTimeFormat(iso = DATE) LocalDate fromDate,
		@RequestParam("toDate") @DateTimeFormat(iso = DATE) LocalDate toDate);
}
