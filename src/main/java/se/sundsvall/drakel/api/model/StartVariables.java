package se.sundsvall.drakel.api.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.Objects;
import se.sundsvall.dept44.common.validators.annotation.ValidUuid;

@Schema(description = """
	The variables a process reads at start, worked out by the sender from the errand. Party ids only: no personal number
	is a process variable.
	""")
public class StartVariables {

	@Schema(description = "Party id of the applicant. Required by every process", example = "cbfdcea3-72d9-40ee-ad9c-4472b6b37bd1")
	@ValidUuid(nullable = true)
	private String applicant;

	@Schema(description = "Party id of the co-applicant, when there is one", example = "5c3a1d02-9b7e-4f61-8a2c-0d4e6f8b1a93")
	@ValidUuid(nullable = true)
	private String coApplicant;

	@Schema(description = "The month applied for, yyyy-MM. Required by every process", example = "2026-12")
	@Pattern(regexp = "[0-9]{4}-(0[1-9]|1[0-2])")
	private String applicationMonth;

	@Schema(description = "First day of the SSBTEK window. Required by the renewal", example = "2026-10-01")
	private LocalDate fromDate;

	@Schema(description = "Last day of the SSBTEK window. Required by the renewal", example = "2026-12-31")
	private LocalDate toDate;

	public static StartVariables create() {
		return new StartVariables();
	}

	public String getApplicant() {
		return applicant;
	}

	public void setApplicant(final String applicant) {
		this.applicant = applicant;
	}

	public StartVariables withApplicant(final String applicant) {
		this.applicant = applicant;
		return this;
	}

	public String getCoApplicant() {
		return coApplicant;
	}

	public void setCoApplicant(final String coApplicant) {
		this.coApplicant = coApplicant;
	}

	public StartVariables withCoApplicant(final String coApplicant) {
		this.coApplicant = coApplicant;
		return this;
	}

	public String getApplicationMonth() {
		return applicationMonth;
	}

	public void setApplicationMonth(final String applicationMonth) {
		this.applicationMonth = applicationMonth;
	}

	public StartVariables withApplicationMonth(final String applicationMonth) {
		this.applicationMonth = applicationMonth;
		return this;
	}

	public LocalDate getFromDate() {
		return fromDate;
	}

	public void setFromDate(final LocalDate fromDate) {
		this.fromDate = fromDate;
	}

	public StartVariables withFromDate(final LocalDate fromDate) {
		this.fromDate = fromDate;
		return this;
	}

	public LocalDate getToDate() {
		return toDate;
	}

	public void setToDate(final LocalDate toDate) {
		this.toDate = toDate;
	}

	public StartVariables withToDate(final LocalDate toDate) {
		this.toDate = toDate;
		return this;
	}

	@Override
	public boolean equals(final Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof final StartVariables that)) {
			return false;
		}
		return Objects.equals(applicant, that.applicant) && Objects.equals(coApplicant, that.coApplicant) && Objects.equals(applicationMonth, that.applicationMonth)
			&& Objects.equals(fromDate, that.fromDate) && Objects.equals(toDate, that.toDate);
	}

	@Override
	public int hashCode() {
		return Objects.hash(applicant, coApplicant, applicationMonth, fromDate, toDate);
	}

	@Override
	public String toString() {
		return "StartVariables{applicant='%s', coApplicant='%s', applicationMonth='%s', fromDate=%s, toDate=%s}"
			.formatted(applicant, coApplicant, applicationMonth, fromDate, toDate);
	}
}
