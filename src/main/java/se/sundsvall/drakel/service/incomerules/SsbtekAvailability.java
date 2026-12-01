package se.sundsvall.drakel.service.incomerules;

import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * Reads the JSON tree rather than a {@code Map}: the FEEL engine's Jackson module binds nested objects to its own map
 * type, which an {@code instanceof Map} test misses. Only the agencies the income rules read count, an assumption
 * pending verksamhetens answer on whether a partial failure counts as a read failure.
 */
public final class SsbtekAvailability {

	private static final String KEY_ERROR = "error";

	private static final List<String> INCOME_BEARING_AGENCIES = List.of("fk", "so", "csn");

	private SsbtekAvailability() {}

	/** An empty basis is a person with no data, not a failure. */
	public static boolean hasReadFailure(final JsonNode basis) {
		if (basis == null || basis.isNull() || basis.isMissingNode() || basis.isEmpty()) {
			return false;
		}
		if (basis.has(KEY_ERROR)) {
			return true;
		}
		return INCOME_BEARING_AGENCIES.stream().anyMatch(agency -> basis.path(agency).has(KEY_ERROR));
	}
}
