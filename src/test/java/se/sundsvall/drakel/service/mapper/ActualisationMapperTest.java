package se.sundsvall.drakel.service.mapper;

import generated.se.sundsvall.lifecareintegrator.CreateActualisationIntakeRequest;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import se.sundsvall.drakel.service.model.ActualisationNames;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.drakel.service.mapper.ActualisationMapper.toCreateActualisationIntakeRequest;

class ActualisationMapperTest {

	@Test
	void toCreateActualisationIntakeRequestNamesEachCatalogueEntry() {
		final var names = new ActualisationNames("Ek Återansökan Digital Ekonomiskt bistånd", "Den enskilde", "Skäl", "Organisation");

		assertThat(toCreateActualisationIntakeRequest("party-id", LocalDate.of(2026, 11, 5), names, true)).isEqualTo(new CreateActualisationIntakeRequest()
			.partyId("party-id")
			.date(LocalDate.of(2026, 11, 5))
			.typeName("Ek Återansökan Digital Ekonomiskt bistånd")
			.reasonName("Skäl")
			.fromWhoName("Den enskilde")
			.organisationName("Organisation")
			.linkExistingCases(true));
	}
}
