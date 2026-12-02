package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.Attachment;
import generated.se.sundsvall.caremanagement.Decision;
import generated.se.sundsvall.caremanagement.FinancialAssistanceData;
import generated.se.sundsvall.caremanagement.FinancialAssistanceView;
import generated.se.sundsvall.caremanagement.PatchErrand;
import generated.se.sundsvall.lifecareintegrator.Actualisation;
import generated.se.sundsvall.lifecareintegrator.CaseService;
import generated.se.sundsvall.lifecareintegrator.Caseworker;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import se.sundsvall.drakel.exception.NonRetryableException;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.lifecareintegrator.LifecareIntegratorIntegration;
import se.sundsvall.drakel.integration.lifecareintegrator.model.ActualisationAttachment;
import se.sundsvall.drakel.service.model.ActualisationNames;

import static generated.se.sundsvall.caremanagement.Attachment.DocumentTypeEnum.CASE_DATA;
import static generated.se.sundsvall.caremanagement.Attachment.DocumentTypeEnum.GENERATED;
import static generated.se.sundsvall.caremanagement.FinancialAssistanceData.ApplicationTypeEnum.NEW;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.configuration.ClockConfiguration.SWEDISH_TIME;
import static se.sundsvall.drakel.service.mapper.ActualisationMapper.toComparableName;
import static se.sundsvall.drakel.service.mapper.ActualisationMapper.toCreateActualisationRequest;
import static se.sundsvall.drakel.service.mapper.ActualisationMapper.toTypeName;

/**
 * Creates the errand's actualisation (case intake) in Lifecare, archives the application onto it, and records it on the
 * errand. Lifecare cannot delete an actualisation, so a retry must never create a second: one recorded on the errand is
 * answered as it is, and once an earlier attempt marked the errand, the actualisation it may have created is looked
 * for in Lifecare first.
 */
@Service
public class ActualisationService {

	static final String DECISION_TYPE_ACTUALISATION = "ACTUALISATION";
	static final String DECISION_CREATED_BY = "drakel";
	static final String CREATED_MESSAGE = "Actualisation created in Lifecare (id %d). %s";
	static final String ADOPTED_MESSAGE = "Actualisation found in Lifecare (id %d) - an earlier attempt had created it, so no second one was made.";
	static final String AMBIGUOUS_EARLIER_ATTEMPT = "Lifecare holds %d actualisations that an earlier attempt of this step may have created (ids %s), "
		+ "and which of them is the errand's cannot be told - none was created. Record the right one on the errand as a Decision(ACTUALISATION) and run the step again.";
	static final String ARCHIVED_MESSAGE = "Application archived to Lifecare as %s.";
	static final String NOTHING_TO_ARCHIVE_MESSAGE = "No application documents to archive.";
	static final String ARCHIVE_FAILED_MESSAGE = "Archiving the application to Lifecare FAILED: %s";

	// care-management's own name for the merge of the applicant's uploads, which tells the two documents apart.
	static final String COMBINED_PDF_FILE_NAME = "sammanstallning.pdf";
	static final String ATTACHMENTS_FILE_NAME = "%s_bilagor.pdf";
	static final String ATTACHMENTS_TITLE = "Bilagor till ansökan %s";
	static final String APPLICATION_FILE_NAME = "%s_ansokan.pdf";
	static final String APPLICATION_TITLE = "Ansökan ekonomiskt bistånd %s";
	// Lifecare's catalogue ids for "Inkommen handling" from "Den enskilde", not code words.
	static final String ARCHIVE_DOCUMENT_TYPE = "1";
	static final String ARCHIVE_SENDER_TYPE = "1";
	static final String ARCHIVE_SENDER_NAME = "Draken";

	private static final Logger LOG = LoggerFactory.getLogger(ActualisationService.class);

	private final CareManagementIntegration careManagementIntegration;
	private final LifecareIntegratorIntegration lifecareIntegratorIntegration;
	private final ActualisationProperties actualisationProperties;

	ActualisationService(final CareManagementIntegration careManagementIntegration, final LifecareIntegratorIntegration lifecareIntegratorIntegration,
		final ActualisationProperties actualisationProperties) {
		this.careManagementIntegration = careManagementIntegration;
		this.lifecareIntegratorIntegration = lifecareIntegratorIntegration;
		this.actualisationProperties = actualisationProperties;
	}

	/** The errand's actualisation id, created now, found from an earlier attempt, or already recorded on the errand. */
	public Integer createActualisation(final String municipalityId, final String namespace, final String errandId, final String applicant, final YearMonth applicationMonth) {
		final var recorded = findRecordedActualisationId(municipalityId, namespace, errandId);
		if (recorded.isPresent()) {
			LOG.info("Errand {} already has Lifecare actualisation {} recorded - not creating another", sanitizeForLogging(errandId), recorded.get());
			return recorded.get();
		}

		final var errand = careManagementIntegration.getFinancialAssistance(municipalityId, namespace, errandId);
		final var intakeDate = toIntakeDate(errand, applicationMonth);
		final var newApplication = isNewApplication(errand);
		final var requestedBefore = careManagementIntegration.markActualisationRequested(municipalityId, namespace, errandId);

		final var caseworker = resolveCaseworker(municipalityId, errandId, applicant, intakeDate);
		final var proposal = lifecareIntegratorIntegration.getActualisationProposal(municipalityId, errandId, applicant);
		final var misses = new ArrayList<String>();
		final var request = toCreateActualisationRequest(applicant, proposal, intakeDate, caseworker.map(Caseworker::getId).orElse(null), toNames(newApplication),
			!newApplication, misses);
		if (!misses.isEmpty()) {
			LOG.warn("Lifecare's actualisation catalogue has no entry for {} - falling back to the first offered value. Check the configured names against the catalogue.",
				String.join(", ", misses));
		}
		final var assignedUserId = caseworker.map(ActualisationService::toAssignedUserId).orElse(null);

		final var earlier = findEarlierAttempt(requestedBefore, municipalityId, namespace, errandId, applicant, intakeDate, toTypeName(proposal, request.getTypeId()));
		if (earlier.isPresent()) {
			adoptActualisation(municipalityId, namespace, errandId, errand, earlier.get(), assignedUserId);
			return earlier.get().getId();
		}

		if (request.getTypeId() == null) {
			throw new NonRetryableException("Lifecare's actualisation proposal for errand '%s' offers no actualisation type".formatted(errandId));
		}
		final var actualisationId = lifecareIntegratorIntegration.createActualisation(municipalityId, errandId, request);
		final var archiveOutcome = archiveApplication(municipalityId, namespace, errandId, errand.getErrandNumber(), actualisationId);
		recordActualisation(municipalityId, namespace, errandId, actualisationId, CREATED_MESSAGE.formatted(actualisationId, archiveOutcome), request.getServiceId(),
			assignedUserId);
		return actualisationId;
	}

	/**
	 * The decision is written before the archive, so a conflict over an actualisation another errand holds stops the step
	 * before anything is uploaded onto it. The archive's outcome is therefore only logged.
	 */
	private void adoptActualisation(final String municipalityId, final String namespace, final String errandId, final FinancialAssistanceView errand,
		final Actualisation actualisation, final String assignedUserId) {
		LOG.warn("Lifecare actualisation {} was created by an earlier attempt of this step - using it instead of creating a second one", actualisation.getId());
		recordActualisation(municipalityId, namespace, errandId, actualisation.getId(), ADOPTED_MESSAGE.formatted(actualisation.getId()), actualisation.getServiceId(),
			assignedUserId);
		final var archiveOutcome = archiveApplication(municipalityId, namespace, errandId, errand.getErrandNumber(), actualisation.getId());
		LOG.info("Adopted Lifecare actualisation {} of errand {}: {}", actualisation.getId(), sanitizeForLogging(errandId), archiveOutcome);
	}

	/** The most recent ACTUALISATION decision whose value is an id, also one a caseworker recorded. */
	private Optional<Integer> findRecordedActualisationId(final String municipalityId, final String namespace, final String errandId) {
		return careManagementIntegration.getDecisions(municipalityId, namespace, errandId).stream()
			.filter(decision -> DECISION_TYPE_ACTUALISATION.equals(decision.getDecisionType()))
			.map(Decision::getValue)
			.filter(StringUtils::hasText)
			.map(ActualisationService::toActualisationId)
			.flatMap(Optional::stream)
			.findFirst();
	}

	/**
	 * The person's actualisation an earlier attempt created: on the intake date and of the type the write would use.
	 * Lifecare gives no creation time and the write carries no errand number, so nothing else identifies it. Several
	 * cannot be told apart, which a person has to resolve. One another errand holds is that errand's, not a candidate.
	 */
	private Optional<Actualisation> findEarlierAttempt(final boolean requestedBefore, final String municipalityId, final String namespace, final String errandId,
		final String applicant, final LocalDate intakeDate, final String typeName) {
		if (!requestedBefore || toComparableName(typeName).isEmpty()) {
			return Optional.empty();
		}
		final var candidates = lifecareIntegratorIntegration.getActualisations(municipalityId, errandId, applicant, intakeDate, intakeDate).stream()
			.filter(Objects::nonNull)
			.filter(actualisation -> actualisation.getId() != null)
			.filter(actualisation -> toComparableName(actualisation.getType()).equals(toComparableName(typeName)))
			.filter(actualisation -> intakeDate.equals(actualisation.getDate()))
			.filter(actualisation -> !isHeldByAnotherErrand(municipalityId, namespace, errandId, actualisation.getId()))
			.toList();
		final var ids = candidates.stream()
			.map(Actualisation::getId)
			.distinct()
			.toList();
		if (ids.size() > 1) {
			throw new NonRetryableException(AMBIGUOUS_EARLIER_ATTEMPT.formatted(ids.size(), ids.stream().map(String::valueOf).collect(Collectors.joining(", "))));
		}
		return candidates.stream().findFirst();
	}

	private boolean isHeldByAnotherErrand(final String municipalityId, final String namespace, final String errandId, final Integer actualisationId) {
		return careManagementIntegration.findActualisationHolder(municipalityId, namespace, errandId, actualisationId)
			.filter(holder -> !errandId.equals(holder))
			.isPresent();
	}

	/**
	 * The decision is the last write: a retry after a failure before it does the others again, which are idempotent, and
	 * a retry after it finds the decision and stops.
	 */
	private void recordActualisation(final String municipalityId, final String namespace, final String errandId, final Integer actualisationId, final String description,
		final Integer serviceId, final String assignedUserId) {
		Optional.ofNullable(serviceId).ifPresent(id -> careManagementIntegration.linkLifecareService(municipalityId, namespace, errandId, id));
		Optional.ofNullable(assignedUserId).filter(StringUtils::hasText)
			.ifPresent(userId -> careManagementIntegration.updateErrand(municipalityId, namespace, errandId, new PatchErrand().assignedUserId(userId)));
		careManagementIntegration.createDecision(municipalityId, namespace, errandId, new Decision()
			.decisionType(DECISION_TYPE_ACTUALISATION)
			.value(String.valueOf(actualisationId))
			.description(description)
			.createdBy(DECISION_CREATED_BY));
	}

	/**
	 * Uploads the errand's first case data document and the merge of the applicant's uploads onto the actualisation.
	 * Best effort: the actualisation exists by now, and a failure that retried the step would only find it again, so the
	 * outcome is answered instead. The exception type only: the answers may carry the applicant's details.
	 */
	private String archiveApplication(final String municipalityId, final String namespace, final String errandId, final String errandNumber, final Integer actualisationId) {
		try {
			final var attachments = careManagementIntegration.getAttachments(municipalityId, namespace, errandId);
			final var documents = new ArrayList<Attachment>();
			attachments.stream().filter(attachment -> CASE_DATA == attachment.getDocumentType()).findFirst().ifPresent(documents::add);
			attachments.stream().filter(attachment -> GENERATED == attachment.getDocumentType() && COMBINED_PDF_FILE_NAME.equals(attachment.getFileName())).findFirst()
				.ifPresent(documents::add);
			if (documents.isEmpty()) {
				LOG.info("No application documents to archive for errand {}", sanitizeForLogging(errandId));
				return NOTHING_TO_ARCHIVE_MESSAGE;
			}

			final var archived = new ArrayList<String>();
			for (final var document : documents) {
				archived.add(uploadDocument(municipalityId, namespace, errandId, errandNumber, actualisationId, document));
			}
			LOG.info("Archived {} application document(s) of errand {} to Lifecare actualisation {}", archived.size(), sanitizeForLogging(errandId), actualisationId);
			return ARCHIVED_MESSAGE.formatted(String.join(", ", archived));
		} catch (final RuntimeException e) {
			LOG.error("Failed to archive the application of errand {} to Lifecare actualisation {} ({})", sanitizeForLogging(errandId), actualisationId, e.getClass().getSimpleName());
			return ARCHIVE_FAILED_MESSAGE.formatted(e.getClass().getSimpleName());
		}
	}

	/** Answers the name the document was archived under, which tells a caseworker in Lifecare whose it is. */
	private String uploadDocument(final String municipalityId, final String namespace, final String errandId, final String errandNumber, final Integer actualisationId,
		final Attachment document) {
		final String fileName;
		final String title;
		if (COMBINED_PDF_FILE_NAME.equals(document.getFileName())) {
			fileName = ATTACHMENTS_FILE_NAME.formatted(errandNumber);
			title = ATTACHMENTS_TITLE.formatted(errandNumber);
		} else {
			fileName = APPLICATION_FILE_NAME.formatted(errandNumber);
			title = APPLICATION_TITLE.formatted(errandNumber);
		}
		final var content = careManagementIntegration.getAttachmentFile(municipalityId, namespace, errandId, document.getId());
		lifecareIntegratorIntegration.addActualisationAttachment(municipalityId, errandId, actualisationId,
			new ActualisationAttachment(ARCHIVE_DOCUMENT_TYPE, ARCHIVE_SENDER_TYPE, title, ARCHIVE_SENDER_NAME, fileName, content));
		return fileName;
	}

	/**
	 * The caseworker named on the applicant's most recent open service, found in Lifecare's user directory by name. Best
	 * effort: without one the actualisation is created without a caseworker.
	 */
	private Optional<Caseworker> resolveCaseworker(final String municipalityId, final String errandId, final String applicant, final LocalDate intakeDate) {
		try {
			return findOpenServiceCaseworkerName(municipalityId, errandId, applicant, intakeDate)
				.flatMap(name -> findUserByFullName(municipalityId, errandId, name));
		} catch (final RuntimeException e) {
			LOG.warn("Could not resolve the caseworker for the actualisation of errand {}; creating it without one ({})", sanitizeForLogging(errandId), e.getClass().getSimpleName());
			return Optional.empty();
		}
	}

	/** Open, not merely recent: an applicant with no open service goes to the default caseworker. */
	private Optional<String> findOpenServiceCaseworkerName(final String municipalityId, final String errandId, final String applicant, final LocalDate intakeDate) {
		return lifecareIntegratorIntegration.getServices(municipalityId, errandId, applicant, intakeDate.minusMonths(actualisationProperties.caseworkerLookbackMonths()), intakeDate)
			.stream()
			.filter(Objects::nonNull)
			.filter(service -> isOpenOn(service, intakeDate))
			.filter(service -> StringUtils.hasText(service.getCaseworker()))
			.max(Comparator.comparing(service -> Optional.ofNullable(service.getStartDate()).orElse(LocalDate.MIN)))
			.map(CaseService::getCaseworker)
			.map(String::trim);
	}

	private Optional<Caseworker> findUserByFullName(final String municipalityId, final String errandId, final String caseworkerName) {
		return lifecareIntegratorIntegration.getUsers(municipalityId, errandId, actualisationProperties.usersLimit()).stream()
			.filter(Objects::nonNull)
			.filter(user -> !Boolean.TRUE.equals(user.getDisabled()))
			.filter(user -> caseworkerName.equalsIgnoreCase(Optional.ofNullable(user.getFullName()).map(String::trim).orElse(null)))
			.findFirst();
	}

	private static boolean isOpenOn(final CaseService service, final LocalDate date) {
		return Optional.ofNullable(service.getEndDate())
			.map(endDate -> !endDate.isBefore(date))
			.orElse(true);
	}

	private static String toAssignedUserId(final Caseworker caseworker) {
		return Optional.ofNullable(caseworker.getNetworkUserId())
			.filter(StringUtils::hasText)
			.orElse(caseworker.getId());
	}

	/**
	 * The day the application was submitted, in Swedish time; the first of the application month when the errand has no
	 * such stamp.
	 */
	private static LocalDate toIntakeDate(final FinancialAssistanceView errand, final YearMonth applicationMonth) {
		return Optional.ofNullable(errand.getCreated())
			.map(created -> created.atZoneSameInstant(SWEDISH_TIME).toLocalDate())
			.orElseGet(() -> applicationMonth.atDay(1));
	}

	private static boolean isNewApplication(final FinancialAssistanceView errand) {
		return Optional.ofNullable(errand.getData())
			.map(FinancialAssistanceData::getApplicationType)
			.filter(NEW::equals)
			.isPresent();
	}

	private ActualisationNames toNames(final boolean newApplication) {
		if (newApplication) {
			return new ActualisationNames(actualisationProperties.newApplicationType(), actualisationProperties.fromWho(), actualisationProperties.reason(),
				actualisationProperties.organisation());
		}
		return new ActualisationNames(actualisationProperties.type(), actualisationProperties.fromWho(), actualisationProperties.reason(), actualisationProperties.organisation());
	}

	private static Optional<Integer> toActualisationId(final String value) {
		try {
			return Optional.of(Integer.valueOf(value.trim()));
		} catch (final NumberFormatException e) {
			return Optional.empty();
		}
	}
}
