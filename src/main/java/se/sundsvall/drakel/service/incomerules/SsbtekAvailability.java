package se.sundsvall.drakel.service.incomerules;

import generated.se.sundsvall.financialaid.AgencyStatus;
import generated.se.sundsvall.financialaid.AgencyStatuses;
import generated.se.sundsvall.financialaid.FinancialAidResponse;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import static generated.se.sundsvall.financialaid.AgencyStatus.ResultEnum.ERROR;
import static java.util.stream.Collectors.joining;

/**
 * Whether an agency the income rules read could not answer, by financial-aid's status per agency. A basis without
 * status, such as a co-applicant who was not read, is no failure.
 */
public final class SsbtekAvailability {

	private SsbtekAvailability() {}

	/**
	 * Each income-bearing agency that answered with an error, as agency, error source and code, such as "fk ERROR BT/403".
	 */
	public static List<String> describeReadFailures(final FinancialAidResponse basis) {
		return Optional.ofNullable(basis)
			.map(FinancialAidResponse::getStatus)
			.map(SsbtekAvailability::streamIncomeBearingAgencies)
			.orElseGet(Stream::empty)
			.filter(agency -> (agency.status() != null) && (agency.status().getResult() == ERROR))
			.map(SsbtekAvailability::toDescription)
			.toList();
	}

	private static Stream<AgencyOutcome> streamIncomeBearingAgencies(final AgencyStatuses statuses) {
		return Stream.of(
			new AgencyOutcome("fk", statuses.getFk()),
			new AgencyOutcome("so", statuses.getSo()),
			new AgencyOutcome("csn", statuses.getCsn()));
	}

	private static String toDescription(final AgencyOutcome agency) {
		final var errorSource = Optional.ofNullable(agency.status().getErrorSource()).map(AgencyStatus.ErrorSourceEnum::getValue).orElse(null);
		final var cause = Stream.of(errorSource, agency.status().getErrorCode())
			.filter(Objects::nonNull)
			.collect(joining("/"));
		return Stream.of(agency.name(), ERROR.getValue(), cause)
			.filter(part -> !part.isEmpty())
			.collect(joining(" "));
	}

	private record AgencyOutcome(String name, AgencyStatus status) {}
}
