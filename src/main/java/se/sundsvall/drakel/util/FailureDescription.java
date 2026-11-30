package se.sundsvall.drakel.util;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.ClientAuthorizationException;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.exception.ServerProblem;
import se.sundsvall.dept44.problem.ThrowableProblem;
import se.sundsvall.drakel.exception.NonRetryableException;

/**
 * A failure described for the incident. The text of another service's answer is left out, since there is no telling
 * what it holds. Our own messages carry ids only and are kept.
 */
public final class FailureDescription {

	// The error decoders write the detail as "<client-id> error: {detail=..., status=503 Service Unavailable, title=...}",
	// keys sorted, so the status they wrote is the one followed by the title or the end.
	private static final Pattern CLIENT_ID = Pattern.compile("^([a-z][a-z-]*) error: ");
	private static final Pattern REMOTE_STATUS_BEFORE_TITLE = Pattern.compile("status=(\\d{3}) [^,}]*, title=");
	private static final Pattern REMOTE_STATUS_AT_END = Pattern.compile("status=(\\d{3}) [^,}]*}$");

	private FailureDescription() {}

	public static String toIncidentText(final Throwable throwable) {
		return switch (throwable) {
			case final ClientProblem problem -> toRemoteAnswerText(problem);
			case final ServerProblem problem -> toRemoteAnswerText(problem);
			// A decoder answers a status outside 4xx and 5xx with a plain problem, so the detail tells, not the type.
			case final ThrowableProblem problem when isAnswerFromAnotherService(problem) -> toRemoteAnswerText(problem);
			case final ThrowableProblem problem -> withDetail("%s %s".formatted(nameOf(problem), statusOf(problem)), problem.getDetail());
			case final NonRetryableException exception -> Optional.ofNullable(exception.getMessage()).orElseGet(() -> nameOf(exception));
			// The registration id is our own configuration and names the service the token was for.
			case final ClientAuthorizationException exception -> toClassNames(exception) + " for " + exception.getClientRegistrationId();
			default -> toClassNames(throwable);
		};
	}

	private static String toClassNames(final Throwable throwable) {
		return nameOf(throwable) + Optional.ofNullable(throwable.getCause())
			.map(cause -> " caused by " + nameOf(cause))
			.orElse("");
	}

	private static boolean isAnswerFromAnotherService(final ThrowableProblem problem) {
		return problem.getDetail() != null && CLIENT_ID.matcher(problem.getDetail()).find();
	}

	private static String toRemoteAnswerText(final ThrowableProblem problem) {
		final var detail = Optional.ofNullable(problem.getDetail()).orElse("");
		final var description = new StringBuilder("%s %s".formatted(nameOf(problem), statusOf(problem)));

		final var clientId = CLIENT_ID.matcher(detail);
		if (clientId.find()) {
			description.append(" from ").append(clientId.group(1));
		}
		Stream.of(REMOTE_STATUS_BEFORE_TITLE, REMOTE_STATUS_AT_END)
			.flatMap(pattern -> pattern.matcher(detail).results())
			.map(result -> HttpStatus.resolve(Integer.parseInt(result.group(1))))
			.filter(Objects::nonNull)
			.findFirst()
			.ifPresent(status -> description.append(" (remote %s %s)".formatted(status.value(), status.getReasonPhrase())));

		return description.toString();
	}

	private static String statusOf(final ThrowableProblem problem) {
		return String.valueOf(problem.getStatusCode().value());
	}

	private static String withDetail(final String prefix, final String detail) {
		return Optional.ofNullable(detail)
			.map(value -> prefix + ": " + value)
			.orElse(prefix);
	}

	private static String nameOf(final Throwable throwable) {
		return throwable.getClass().getSimpleName();
	}
}
