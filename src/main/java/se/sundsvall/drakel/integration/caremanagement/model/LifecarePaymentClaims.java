package se.sundsvall.drakel.integration.caremanagement.model;

import java.util.List;

/** The answer of care-management's draft call that tells which of the given Lifecare payments another errand holds. */
public record LifecarePaymentClaims(List<String> claimedElsewhere) {
}
