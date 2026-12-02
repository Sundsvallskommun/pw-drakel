package se.sundsvall.drakel.integration.caremanagement.model;

import java.util.List;

/** The body of care-management's draft call that links Lifecare payments to an errand. */
public record LifecarePaymentsLink(List<String> paymentIds) {
}
