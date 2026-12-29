# 0017 The actualisation in two steps

**Status:** accepted, 2026-12-07. Supersedes the actualisation part of [0012](0012-write-order-in-the-lifecare-steps.md).
Amended by [0020](0020-actualisation-through-the-intake.md), which creates the actualisation with one call.

## Context

One step created the actualisation in Lifecare and then wrote it to api-service-caremanagement. Lifecare cannot
delete an actualisation, and an actualisation carries nothing that ties it to the errand. So that a retry would never
create a second, [0012](0012-write-order-in-the-lifecare-steps.md) had the step mark the errand before the create,
search Lifecare after a retry, and ask care-management which errand held each candidate. That needed four calls
care-management did not have, and the step raised incidents in a real environment on the first of them.

The failure that happens in practice is the write to care-management failing after the create. A create call that
times out although Lifecare created the actualisation has not been seen.

## Decision

- Two steps. `create_actualisation` creates the actualisation and completes with its id as a process variable, which
  the engine stores in the same transaction as the completion. `record_actualisation` writes it to care-management and
  archives the application onto it. A failed record step retries without touching the create.
- A failed create counts as not done and is retried like any failure. Nothing searches Lifecare for an earlier
  attempt.
- care-management records the actualisation, its service and the caseworker in one call,
  `PUT …/financial-assistance/{errandId}/actualisation`: one transaction, a repeat with the same id changes nothing,
  409 when the errand holds another id or another errand holds this one. care-management writes the
  `Decision(ACTUALISATION)` itself.
- For an errand that already has an `ACTUALISATION` decision the create step creates nothing and the record step is
  skipped, so nothing is archived.
- The archive is best effort, since Lifecare has no idempotent upload. Its outcome goes to care-management as an
  activity in the record step's report.
- The record step takes the actualisation id, its service and the caseworker from the variables the create step
  wrote. This narrows [0009](0009-process-steps-call-lifecare.md): Lifecare ids still never come from a variable a
  client sets.

## Consequences

- A create that times out in Lifecare but went through leaves a second actualisation, which Lifecare cannot delete.
  The 409 does not catch it, since care-management never got the first id. If it happens, it is handled then.
- care-management needs one call instead of four, see
  [integrations/care-management.md](../integrations/care-management.md).
- Anyone who can change variables in Cockpit can change the id the record step writes.
- The three models have two steps and a gateway where they had one step.
- An instance that stands on the old model's `create_actualisation` when the new models are deployed is created but
  never recorded. It has to be moved or started again.

