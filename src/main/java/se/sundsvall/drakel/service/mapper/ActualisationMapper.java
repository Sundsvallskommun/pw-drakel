package se.sundsvall.drakel.service.mapper;

import generated.se.sundsvall.lifecareintegrator.CreateActualisationIntakeRequest;
import java.time.LocalDate;
import se.sundsvall.drakel.service.model.ActualisationNames;

public final class ActualisationMapper {

	private ActualisationMapper() {}

	/**
	 * The actualisation for the applicant on the intake date, named by catalogue names. A new application links none of
	 * the person's services or investigations, since it opens an investigation of its own.
	 */
	public static CreateActualisationIntakeRequest toCreateActualisationIntakeRequest(final String applicant, final LocalDate date, final ActualisationNames names,
		final boolean linkExistingCases) {
		return new CreateActualisationIntakeRequest()
			.partyId(applicant)
			.date(date)
			.typeName(names.type())
			.reasonName(names.reason())
			.fromWhoName(names.fromWho())
			.organisationName(names.organisation())
			.linkExistingCases(linkExistingCases);
	}
}
