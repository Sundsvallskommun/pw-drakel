package se.sundsvall.drakel.service.mapper;

import generated.se.sundsvall.lifecareintegrator.ActualisationProposal;
import generated.se.sundsvall.lifecareintegrator.ActualisationType;
import generated.se.sundsvall.lifecareintegrator.Lookup;
import generated.se.sundsvall.lifecareintegrator.ProposalCase;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import static java.util.Optional.ofNullable;

public final class ActualisationMapper {

	private ActualisationMapper() {}

	/**
	 * The person's open service of a type the named actualisation type accepts: the financial assistance service, not
	 * another one the person has open elsewhere in socialtjänsten. Empty when there is none.
	 */
	public static Optional<Integer> toFinancialAssistanceServiceId(final ActualisationProposal proposal, final String typeName) {
		return findActualisationType(proposal, typeName, new ArrayList<>())
			.flatMap(type -> findLinkedId(proposal.getServices(), type.getServiceTypes()));
	}

	/** The type with the configured name, or the first offered one, the miss noted. */
	static Optional<ActualisationType> findActualisationType(final ActualisationProposal proposal, final String typeName, final List<String> misses) {
		final var candidates = ofNullable(proposal.getActualisationTypes()).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.filter(type -> type.getId() != null)
			.toList();
		final var named = candidates.stream()
			.filter(type -> toComparableName(type.getName()).equals(toComparableName(typeName)))
			.findFirst();
		if (named.isEmpty() && !candidates.isEmpty()) {
			misses.add("type=" + typeName);
		}
		return named.or(() -> candidates.stream().findFirst());
	}

	/**
	 * The first case whose type the actualisation type accepts. An empty accepted list means the type takes no such link,
	 * which Lifecare refuses when one is sent anyway.
	 */
	static Optional<Integer> findLinkedId(final List<ProposalCase> cases, final List<Lookup> acceptedTypes) {
		final var accepted = ofNullable(acceptedTypes).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.map(Lookup::getId)
			.filter(Objects::nonNull)
			.collect(Collectors.toSet());
		return ofNullable(cases).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.filter(proposalCase -> proposalCase.getId() != null)
			.filter(proposalCase -> accepted.contains(proposalCase.getType()))
			.findFirst()
			.map(ProposalCase::getId);
	}

	static String toComparableName(final String name) {
		return ofNullable(name).map(value -> value.trim().toLowerCase()).orElse("");
	}
}
