package se.sundsvall.drakel.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import se.sundsvall.drakel.Application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.MOCK;

@SpringBootTest(classes = Application.class, webEnvironment = MOCK)
@ActiveProfiles("junit")
class ActualisationPropertiesTest {

	@Autowired
	private ActualisationProperties properties;

	@Test
	void readsTheCatalogueNamesAndLimitsFromTheConfiguration() {
		assertThat(properties).isEqualTo(new ActualisationProperties(
			"Ek Återansökan Digital Ekonomiskt bistånd",
			"EK Nyansökan Digital Ekonomiskt bistånd",
			"Den enskilde",
			"Ekonomiskt bistånd",
			"Ekonomiskt bistånd",
			36,
			1000));
	}
}
