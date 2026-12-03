package se.sundsvall.drakel.service.mapper;

import generated.se.sundsvall.lifecareintegrator.ActualisationProposal;
import generated.se.sundsvall.lifecareintegrator.ActualisationType;
import generated.se.sundsvall.lifecareintegrator.CreateActualisationRequest;
import generated.se.sundsvall.lifecareintegrator.Lookup;
import generated.se.sundsvall.lifecareintegrator.Organization;
import generated.se.sundsvall.lifecareintegrator.ProposalCase;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.util.StringUtils;
import se.sundsvall.drakel.service.model.ActualisationNames;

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

	/**
	 * The actualisation for the applicant on the intake date, with the codes looked up in the proposal by the configured
	 * names. A name the proposal lacks falls back to the first offered entry and is noted in {@code misses}. Reason and
	 * from-who are the chosen type's own lists. A new application links none of the person's services or
	 * investigations, since it opens an investigation of its own; otherwise an accepted service wins over an accepted
	 * investigation, as Lifecare takes one link only.
	 */
	public static CreateActualisationRequest toCreateActualisationRequest(final String applicant, final ActualisationProposal proposal, final LocalDate date,
		final String caseworkerId, final ActualisationNames names, final boolean linkExistingCases, final List<String> misses) {

		final var request = new CreateActualisationRequest()
			.partyId(applicant)
			.date(date);
		ofNullable(caseworkerId).filter(StringUtils::hasText).ifPresent(request::caseworkerId);

		findActualisationType(proposal, names.type(), misses).ifPresent(type -> {
			request.typeId(type.getId());
			findIdByName(type.getReasons(), names.reason(), "reason", misses).ifPresent(request::reasonId);
			findIdByName(type.getFromWho(), names.fromWho(), "fromWho", misses).ifPresent(request::fromWhoId);
			if (Boolean.TRUE.equals(type.getSpecifyTypeMandatory())) {
				findFirstId(proposal.getSpecifyTypes()).ifPresent(request::specifiesId);
			}
			if (Boolean.TRUE.equals(type.getWorkingStatus())) {
				findFirstNamedId(proposal.getWorkingStatus()).ifPresent(request::workingStatusId);
			}
			if (linkExistingCases) {
				findLinkedId(proposal.getServices(), type.getServiceTypes()).ifPresentOrElse(request::serviceId,
					() -> findLinkedId(proposal.getInvestigations(), type.getInvestigationTypes()).ifPresent(request::investigationId));
			}
		});
		findOrganization(proposal, names.organisation(), misses).ifPresent(organization -> {
			request.organisationId(organization.getId());
			request.organisationUnitId(organization.getUnitId());
		});
		return request;
	}

	/** The name of the proposal's actualisation type with the given id, or null when it has none. */
	public static String toTypeName(final ActualisationProposal proposal, final Integer typeId) {
		return ofNullable(proposal.getActualisationTypes()).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.filter(type -> type.getId() != null && type.getId().equals(typeId))
			.findFirst()
			.map(ActualisationType::getName)
			.orElse(null);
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

	private static Optional<Organization> findOrganization(final ActualisationProposal proposal, final String organisationName, final List<String> misses) {
		final var candidates = ofNullable(proposal.getOrganizations()).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.filter(organization -> organization.getId() != null)
			.toList();
		final var named = candidates.stream()
			.filter(organization -> toComparableName(organization.getName()).equals(toComparableName(organisationName)))
			.findFirst();
		if (named.isEmpty() && !candidates.isEmpty()) {
			misses.add("organisation=" + organisationName);
		}
		return named.or(() -> candidates.stream().findFirst());
	}

	private static Optional<Integer> findIdByName(final List<Lookup> candidates, final String wanted, final String field, final List<String> misses) {
		final var withId = ofNullable(candidates).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.filter(candidate -> candidate.getId() != null)
			.toList();
		final var named = withId.stream()
			.filter(candidate -> toComparableName(candidate.getName()).equals(toComparableName(wanted)))
			.findFirst();
		if (named.isEmpty() && !withId.isEmpty()) {
			misses.add(field + "=" + wanted);
		}
		return named.or(() -> withId.stream().findFirst()).map(Lookup::getId);
	}

	private static Optional<Integer> findFirstId(final List<Lookup> candidates) {
		return ofNullable(candidates).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.map(Lookup::getId)
			.filter(Objects::nonNull)
			.findFirst();
	}

	/**
	 * The working status list leads with an unnamed placeholder meaning no status, which a type that requires one refuses.
	 */
	private static Optional<Integer> findFirstNamedId(final List<Lookup> candidates) {
		return ofNullable(candidates).orElseGet(List::of).stream()
			.filter(Objects::nonNull)
			.filter(candidate -> candidate.getId() != null)
			.filter(candidate -> StringUtils.hasText(candidate.getName()))
			.map(Lookup::getId)
			.findFirst();
	}

	/** Catalogue names are compared trimmed and in lower case. */
	public static String toComparableName(final String name) {
		return ofNullable(name).map(value -> value.trim().toLowerCase()).orElse("");
	}
}
