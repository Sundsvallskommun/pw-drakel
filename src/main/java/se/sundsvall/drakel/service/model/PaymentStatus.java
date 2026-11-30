package se.sundsvall.drakel.service.model;

/**
 * Whether the payments of a granted errand have gone out. The detail is one of care-management's own status texts,
 * which carry counts and months only, never a name, a personal number or an amount.
 */
public record PaymentStatus(boolean effectuated, String detail, boolean overdue) {

	/** What a payment status that care-management answers without is taken as: not paid yet, nothing to add. */
	public static PaymentStatus unknown() {
		return new PaymentStatus(false, "", false);
	}
}
