package se.sundsvall.drakel.service.incomerules;

import generated.se.sundsvall.financialaid.AgencyStatus;
import generated.se.sundsvall.financialaid.AgencyStatuses;
import generated.se.sundsvall.financialaid.FinancialAidResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static generated.se.sundsvall.financialaid.AgencyStatus.ErrorSourceEnum.BT;
import static generated.se.sundsvall.financialaid.AgencyStatus.ErrorSourceEnum.SSBT;
import static generated.se.sundsvall.financialaid.AgencyStatus.ResultEnum.ERROR;
import static org.assertj.core.api.Assertions.assertThat;

class SsbtekAvailabilityTest {

	private static FinancialAidResponse createBasis(final AgencyStatuses statuses) {
		return new FinancialAidResponse().fk(Map.of()).status(statuses);
	}

	private static AgencyStatus createError(final AgencyStatus.ErrorSourceEnum errorSource, final String errorCode) {
		return new AgencyStatus().result(ERROR).errorSource(errorSource).errorCode(errorCode);
	}

	@Test
	void describesAnIncomeBearingAgencyThatAnsweredWithAnError() {
		assertThat(SsbtekAvailability.describeReadFailures(createBasis(new AgencyStatuses().fk(createError(BT, "403"))))).containsExactly("fk ERROR BT/403");
		assertThat(SsbtekAvailability.describeReadFailures(createBasis(new AgencyStatuses().so(createError(SSBT, "1"))))).containsExactly("so ERROR SSBT/1");
		assertThat(SsbtekAvailability.describeReadFailures(createBasis(new AgencyStatuses().csn(createError(BT, "2001"))))).containsExactly("csn ERROR BT/2001");
	}

	/** SSBTEK can leave an agency out of its answer, which financial-aid reports as ERROR without a source or code. */
	@Test
	void describesAnAgencyLeftOutOfTheAnswerWithoutACause() {
		assertThat(SsbtekAvailability.describeReadFailures(createBasis(new AgencyStatuses().fk(createError(null, null))))).containsExactly("fk ERROR");
	}

	@Test
	void describesEveryFailedIncomeBearingAgency() {
		assertThat(SsbtekAvailability.describeReadFailures(createBasis(new AgencyStatuses()
			.fk(new AgencyStatus().result(AgencyStatus.ResultEnum.DATA))
			.so(createError(BT, "303"))
			.csn(createError(SSBT, "1")))))
			.containsExactly("so ERROR BT/303", "csn ERROR SSBT/1");
	}

	/** af, skv, tns and miv carry no income the rules evaluate, so an error there does not stop the run. */
	@Test
	void ignoresAnErrorInAnAgencyTheRulesDoNotRead() {
		assertThat(SsbtekAvailability.describeReadFailures(createBasis(new AgencyStatuses()
			.af(createError(BT, "303"))
			.skv(createError(BT, "1"))
			.tns(createError(BT, "1"))
			.miv(createError(BT, "1"))))).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(value = AgencyStatus.ResultEnum.class, names = "ERROR", mode = EnumSource.Mode.EXCLUDE)
	void countsAnAgencyThatDidNotAnswerWithAnErrorAsNoReadFailure(final AgencyStatus.ResultEnum result) {
		final var status = new AgencyStatus().result(result);

		assertThat(SsbtekAvailability.describeReadFailures(createBasis(new AgencyStatuses().fk(status).so(status).csn(status)))).isEmpty();
	}

	/** A co-applicant who was not read, or an answer from a financial-aid that sends no status. */
	@Test
	void countsABasisWithoutStatusAsNoReadFailure() {
		assertThat(SsbtekAvailability.describeReadFailures(new FinancialAidResponse())).isEmpty();
		assertThat(SsbtekAvailability.describeReadFailures(createBasis(new AgencyStatuses()))).isEmpty();
		assertThat(SsbtekAvailability.describeReadFailures(null)).isEmpty();
	}
}
