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
import org.junit.jupiter.api.Test;
import se.sundsvall.drakel.service.model.ActualisationNames;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.service.mapper.ActualisationMapper.toCreateActualisationRequest;
import static se.sundsvall.drakel.service.mapper.ActualisationMapper.toFinancialAssistanceServiceId;
import static se.sundsvall.drakel.service.mapper.ActualisationMapper.toTypeName;

class ActualisationMapperTest {

	private static final String TYPE = "Ek Återansökan Digital Ekonomiskt bistånd";
	private static final ActualisationNames NAMES = new ActualisationNames(TYPE, "Den enskilde", "Ekonomiskt bistånd", "Ekonomiskt bistånd");

	@Test
	void toFinancialAssistanceServiceIdIsTheServiceOfATypeTheNamedTypeAccepts() {
		final var proposal = new ActualisationProposal()
			.actualisationTypes(List.of(
				new ActualisationType().id(1).name("Annan").serviceTypes(List.of(new Lookup().id(99))),
				new ActualisationType().id(2).name("  ek återansökan digital ekonomiskt bistånd ").serviceTypes(List.of(new Lookup().id(27), new Lookup()))))
			.services(List.of(new ProposalCase().id(1234).type(99), new ProposalCase().type(27), new ProposalCase().id(7700).type(27)));

		assertThat(toFinancialAssistanceServiceId(proposal, TYPE)).contains(7700);
	}

	@Test
	void toFinancialAssistanceServiceIdFallsBackOnTheFirstOfferedType() {
		final var proposal = new ActualisationProposal()
			.actualisationTypes(List.of(new ActualisationType().name("No id"), new ActualisationType().id(1).name("Annan").serviceTypes(List.of(new Lookup().id(27)))))
			.services(List.of(new ProposalCase().id(7700).type(27)));

		assertThat(toFinancialAssistanceServiceId(proposal, TYPE)).contains(7700);
	}

	@Test
	void toFinancialAssistanceServiceIdIsEmptyWhenTheTypeAcceptsNoService() {
		final var proposal = new ActualisationProposal()
			.actualisationTypes(List.of(new ActualisationType().id(1).name(TYPE).serviceTypes(null)))
			.services(List.of(new ProposalCase().id(7700).type(27)));

		assertThat(toFinancialAssistanceServiceId(proposal, TYPE)).isEmpty();
	}

	@Test
	void toFinancialAssistanceServiceIdIsEmptyWithoutTypesOrServices() {
		assertThat(toFinancialAssistanceServiceId(new ActualisationProposal().actualisationTypes(null), TYPE)).isEmpty();
		assertThat(toFinancialAssistanceServiceId(new ActualisationProposal()
			.actualisationTypes(List.of(new ActualisationType().id(1).name(TYPE).serviceTypes(List.of(new Lookup().id(27)))))
			.services(null), TYPE)).isEmpty();
	}

	@Test
	void toCreateActualisationRequestFallsBackOnTheFirstOfferedEntriesAndNotesEachMiss() {
		final var proposal = new ActualisationProposal()
			.actualisationTypes(List.of(new ActualisationType().id(1).name("Annan typ")
				.reasons(List.of(new Lookup().name("No id"), new Lookup().id(11).name("Annat skäl")))
				.fromWho(List.of(new Lookup().id(21).name("Annan")))
				.serviceTypes(List.of(new Lookup().id(27)))
				.investigationTypes(List.of(new Lookup().id(5)))
				.specifyTypeMandatory(true)
				.workingStatus(true)))
			.specifyTypes(List.of(new Lookup()))
			.workingStatus(List.of(new Lookup().id(0).name("")))
			.organizations(List.of(new Organization().name("No id"), new Organization().id(51).unitId("100").name("Annan")))
			.services(List.of(new ProposalCase().id(7700).type(28)))
			.investigations(List.of(new ProposalCase().id(8800).type(5)));
		final var misses = new ArrayList<String>();

		final var request = toCreateActualisationRequest("party-id", proposal, LocalDate.of(2026, 11, 5), " ", NAMES, true, misses);

		assertThat(request).isEqualTo(new CreateActualisationRequest()
			.partyId("party-id")
			.date(LocalDate.of(2026, 11, 5))
			.typeId(1)
			.reasonId(11)
			.fromWhoId(21)
			.investigationId(8800)
			.organisationId(51)
			.organisationUnitId("100"));
		assertThat(misses).containsExactly("type=" + TYPE, "reason=Ekonomiskt bistånd", "fromWho=Den enskilde", "organisation=Ekonomiskt bistånd");
	}

	@Test
	void toCreateActualisationRequestWithAnEmptyProposalNamesOnlyTheApplicantAndDay() {
		final var misses = new ArrayList<String>();

		assertThat(toCreateActualisationRequest("party-id", new ActualisationProposal(), LocalDate.of(2026, 11, 5), "4711", NAMES, true, misses))
			.isEqualTo(new CreateActualisationRequest().partyId("party-id").date(LocalDate.of(2026, 11, 5)).caseworkerId("4711"));
		assertThat(misses).isEmpty();
	}

	@Test
	void toTypeNameIsTheNameOfTheTypeWithTheId() {
		final var proposal = new ActualisationProposal().actualisationTypes(List.of(new ActualisationType().name("No id"), new ActualisationType().id(1).name(TYPE)));

		assertThat(toTypeName(proposal, 1)).isEqualTo(TYPE);
		assertThat(toTypeName(proposal, 2)).isNull();
		assertThat(toTypeName(proposal, null)).isNull();
	}

	@Test
	void findActualisationTypeNotesAMissOnlyWhenSomethingWasOffered() {
		final var misses = new ArrayList<String>();

		ActualisationMapper.findActualisationType(new ActualisationProposal(), TYPE, misses);
		assertThat(misses).isEmpty();

		ActualisationMapper.findActualisationType(new ActualisationProposal().actualisationTypes(List.of(new ActualisationType().id(1).name("Annan"))), TYPE, misses);
		assertThat(misses).containsExactly("type=" + TYPE);
	}
}
