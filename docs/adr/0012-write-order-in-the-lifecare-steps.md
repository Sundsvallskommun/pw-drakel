# 0012 Write order in the Lifecare steps

**Status:** superseded, the actualisation part by [0017](0017-actualisation-in-two-steps.md) and the payment status
part by [0018](0018-payment-status-reads-linked-payments.md).

## Context

The actualisation and payment status steps write to Lifecare and then to api-service-caremanagement in several calls.
A step can fail between any two of them and run again. Lifecare cannot delete an actualisation. A person can have
more than one errand, so an actualisation or a payment found in Lifecare for the applicant may belong to another
errand.

## Decision

The actualisation step (`CreateActualisationTask`) runs in this order:

1. When care-management already has an `ACTUALISATION` decision for the errand, the step is done.
2. It marks the errand with `POST …/actualisation-request`. Without a 409 it creates the actualisation in Lifecare. A
   409 means an earlier attempt marked it, so the actualisation may already exist there.
3. After a 409 it looks in Lifecare for actualisations of the applicant on the intake day with the expected type,
   asks care-management which errand holds each one, and leaves out those another errand holds. None left: it creates
   one. One left: it adopts it. Several left: an incident, for a person to resolve.
4. A created actualisation gets the application archived onto it first: the application PDF and the merged
   attachments, read from care-management and uploaded as attachments to the actualisation in Lifecare.
5. It then writes to care-management: the Lifecare service id, the caseworker (`assignedUserId`), and last the
   `ACTUALISATION` decision. The decision is the marker: a retry that finds it stops at 1, and a retry before it repeats
   the other writes, which are idempotent.
6. An adopted actualisation is recorded (5) before the archive (4), so a 409 on the decision from care-management,
   when another errand turns out to hold it, stops the step before anything is uploaded onto that errand's
   actualisation.

The payment status step (`CheckPaymentStatusTask`), before counting the payments on the errand's service, asks
care-management which of them another errand holds and leaves those out. When all the rest are paid it links them in
one call, the whole list or nothing. A 409 on that link call is retried as a step failure, and the retry asks again.

## Consequences

- The steps depend on care-management calls that its contract does not have yet, see
  [integrations/care-management.md](../integrations/care-management.md).
- Each candidate actualisation costs one call to care-management.
- Two errands that reach for the same payment do not both get it: one is answered 409 and runs again.
- An archive that fails is logged and does not fail the step; the application is then missing from the actualisation.

