# 0016 Starting an errand again retries the step on an incident

**Status:** accepted, 2026-12-02

## Context

A step on an incident gets a new attempt when care-management sends an `UPDATE` with subtype `ERRAND` or `DECISION`.
A fix care-management sends no event about, such as an attachment or a parameter, gives no retry, and the client has
no way to ask for one. pw-alkt has Support Management offer a start again once the process has FAILED, sent as
`UPDATE` with subtype `PROCESS`.

## Decision

An `UPDATE` with subtype `PROCESS` gives every external task of the errand's running instances that has no retries
left one more attempt, as `ERRAND` and `DECISION` do, and correlates no message. The client asks for it through
care-management, which shows the action once the process is reported FAILED. The frontend never calls this service.
The retry on `ERRAND` and `DECISION` stays.

## Consequences

- The same contract as pw-alkt. care-management needs no new event type, only to send this subtype, see
  [todo/care-management.md](../todo/care-management.md).
- Every step must tolerate running again. The Lifecare steps are built for it
  ([0017](0017-actualisation-in-two-steps.md), [0018](0018-payment-status-reads-linked-payments.md)).
- A retry of a fault that is not fixed gives a new incident and a new Slack alert.
- A retry gets the retries the engine gives it, one attempt, so a passing fault in that attempt is an incident again.
- The answer is 202. The result reaches care-management later through the process reports.

