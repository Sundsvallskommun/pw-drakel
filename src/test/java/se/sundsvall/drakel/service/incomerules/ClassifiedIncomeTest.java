package se.sundsvall.drakel.service.incomerules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import se.sundsvall.dept44.configuration.ObjectMapperConfiguration;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class ClassifiedIncomeTest {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(ObjectMapperConfiguration.class, JacksonAutoConfiguration.class));

	/** The JSON is care-management's contract: its ClassifiedIncome and SsbtekIncome read these keys. */
	@Test
	void serialisesToTheKeysCareManagementReads() {
		final var income = new SsbtekIncome("Bostadsbidrag", "Bostadsbidrag till barnfamiljer", "Preliminärt bostadsbidrag", new BigDecimal("855.10"),
			LocalDate.of(2026, Month.JUNE, 25), LocalDate.of(2026, Month.JUNE, 1), LocalDate.of(2026, Month.JUNE, 30), new BigDecimal("30"),
			ApplicantRole.CHILD, "child-party-id");
		final var classifiedIncome = new ClassifiedIncome(income, "TA_MED", "Bostadsbidrag", true, "Ta med", true);

		contextRunner.run(context -> assertThat(context.getBean(JsonMapper.class).writeValueAsString(List.of(classifiedIncome))).isEqualTo("""
			[{"income":{"forman":"Bostadsbidrag","delforman":"Bostadsbidrag till barnfamiljer","beloppstyp":"Preliminärt bostadsbidrag",\
			"netAmount":855.10,"period":"2026-06-25","periodFran":"2026-06-01","periodTill":"2026-06-30","dagar":30,"role":"CHILD",\
			"partyId":"child-party-id"},"atgard":"TA_MED","normberakning":"Bostadsbidrag","varning":true,"regel":"Ta med",\
			"jamforelseperiod":true}]"""));
	}
}
