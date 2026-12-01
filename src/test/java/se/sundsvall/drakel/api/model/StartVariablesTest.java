package se.sundsvall.drakel.api.model;

import java.time.LocalDate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.google.code.beanmatchers.BeanMatchers.hasValidBeanConstructor;
import static com.google.code.beanmatchers.BeanMatchers.hasValidBeanEquals;
import static com.google.code.beanmatchers.BeanMatchers.hasValidBeanHashCode;
import static com.google.code.beanmatchers.BeanMatchers.hasValidBeanToString;
import static com.google.code.beanmatchers.BeanMatchers.hasValidGettersAndSetters;
import static com.google.code.beanmatchers.BeanMatchers.registerValueGenerator;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.CoreMatchers.allOf;
import static org.hamcrest.MatcherAssert.assertThat;

class StartVariablesTest {

	@BeforeAll
	static void setup() {
		registerValueGenerator(() -> LocalDate.now().plusDays(java.util.concurrent.ThreadLocalRandom.current().nextInt(1000)), LocalDate.class);
	}

	@Test
	void testBean() {
		assertThat(StartVariables.class, allOf(
			hasValidBeanConstructor(),
			hasValidGettersAndSetters(),
			hasValidBeanHashCode(),
			hasValidBeanEquals(),
			hasValidBeanToString()));
	}

	@Test
	void testNoDirtOnCreatedBean() {
		assertThat(StartVariables.create()).hasAllNullFieldsOrProperties();
	}

	@Test
	void testBuilderMethods() {
		final var applicant = randomUUID().toString();
		final var coApplicant = randomUUID().toString();
		final var fromDate = LocalDate.of(2026, 10, 1);
		final var toDate = LocalDate.of(2026, 12, 31);

		final var bean = StartVariables.create()
			.withApplicant(applicant)
			.withCoApplicant(coApplicant)
			.withApplicationMonth("2026-12")
			.withFromDate(fromDate)
			.withToDate(toDate);

		assertThat(bean).hasNoNullFieldsOrProperties();
		assertThat(bean.getApplicant()).isEqualTo(applicant);
		assertThat(bean.getCoApplicant()).isEqualTo(coApplicant);
		assertThat(bean.getApplicationMonth()).isEqualTo("2026-12");
		assertThat(bean.getFromDate()).isEqualTo(fromDate);
		assertThat(bean.getToDate()).isEqualTo(toDate);
	}
}
