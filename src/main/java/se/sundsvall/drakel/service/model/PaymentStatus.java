package se.sundsvall.drakel.service.model;

/** The detail is empty once the payments are effectuated. */
public record PaymentStatus(boolean effectuated, String detail, boolean overdue) {
}
