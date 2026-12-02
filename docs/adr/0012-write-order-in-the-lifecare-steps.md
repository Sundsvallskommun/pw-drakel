# 0012 Write order in the Lifecare steps

**Status:** accepted, 2026-12-02

## Context

The actualisation and payment status steps write to Lifecare and then to api-service-caremanagement in several calls.
A step can fail between any two of them and run again. Lifecare cannot delete an actualisation. A person can have
more than one errand, so an actualisation or a payment found in Lifecare for the applicant may belong to another
errand.

## Decision

- The actualisation step marks the errand first (`POST …/actualisation-request`, 409 on a later attempt). It writes
  the Lifecare service, then the caseworker, and last the `ACTUALISATION` decision. The decision is the marker: a
  retry that finds it stops there, and a retry before it repeats the other writes, which are idempotent.
- A created actualisation is archived before it is recorded. One adopted from an earlier attempt is recorded first, so
  a 409 on the decision stops the step before anything is uploaded onto another errand's actualisation.
- Before adopting, the step asks care-management which errand holds each candidate actualisation and leaves out those
  another errand holds.
- Before counting the payments on the service, the payment status step asks care-management which of them another
  errand holds. It links the paid ones in one call, the whole list or nothing. A 409 there is retried, and the retry
  asks again.

## Consequences

- The steps depend on care-management calls that its contract does not have yet, see
  [todo/care-management.md](../todo/care-management.md).
- Each candidate actualisation costs one call to care-management.
- Two errands that reach for the same payment do not both get it: one is answered 409 and runs again.
- Several candidates that no other errand holds still raise an incident for a person to resolve.

