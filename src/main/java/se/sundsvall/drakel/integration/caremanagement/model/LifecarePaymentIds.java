package se.sundsvall.drakel.integration.caremanagement.model;

import java.util.List;

/** The body of care-management's draft calls that claim and link Lifecare payments for an errand. */
public record LifecarePaymentIds(List<String> paymentIds) {
}
