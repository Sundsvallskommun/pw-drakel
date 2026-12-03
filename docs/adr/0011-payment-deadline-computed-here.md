# 0011 The payment deadline is computed here

**Status:** accepted, 2026-12-02

## Context

The payment status step moved from api-service-caremanagement to this service
([0009](0009-process-steps-call-lifecare.md)). care-management computed when a granted errand's payment was overdue:
three working days after the decision. The step needs that deadline on every run. It could ask care-management for
it, share a calendar library with it, or compute it here.

## Decision

- `PaymentStatusService` computes the deadline as three working days after the decision day. Each `PAYMENT` decision
  on the errand counts from its `decisionDate`, or, without one, from the Swedish date it was created; the decision day
  is the earliest of these, and today when the errand has no `PAYMENT` decision. `paymentOverdue` is true from the
  day after the deadline, while the payments are not effectuated.
- `WorkingDayCalendar` in this service counts the municipality's office days: weekdays that are neither a public
  holiday under lag (1989:253) nor midsommar-, jul- or nyårsafton. Today's date is taken in Swedish time.

## Consequences

- The step asks care-management for no deadline, only for the errand and its decisions.
- care-management has a calendar of its own for the day check. The two are separate code and can drift apart; a change
  to which days the office is closed has to be made in both.
- An errand without a payment decision gets today as its decision day, so a gap postpones the notice and never sends
  it early.

