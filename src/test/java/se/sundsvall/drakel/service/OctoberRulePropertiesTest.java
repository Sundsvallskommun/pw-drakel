package se.sundsvall.drakel.service;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import se.sundsvall.drakel.Application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.MOCK;

@SpringBootTest(classes = Application.class, webEnvironment = MOCK)
@ActiveProfiles("junit")
class OctoberRulePropertiesTest {

	@Autowired
	private OctoberRuleProperties properties;

	@Test
	void readsTheWarningFromTheConfiguration() {
		assertThat(properties.warning()).isEqualTo("Hushållet har en ungdom 18–20 år – kontrollera om ungdomen ska ha studiehjälp");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = " ")
	void refusesAMissingWarning(final String warning) {
		try (final var factory = Validation.buildDefaultValidatorFactory()) {
			assertThat(factory.getValidator().validate(new OctoberRuleProperties(warning))).isNotEmpty();
		}
	}
}
