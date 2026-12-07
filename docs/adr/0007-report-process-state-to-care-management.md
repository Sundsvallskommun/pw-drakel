# 0007 Report each process's state to care-management

**Status:** accepted, 2026-12-01. Amended by [0008](0008-no-signal-events.md) (care-management has no signal
endpoint and no `awaitingSignals` any more), [0013](0013-report-a-step-that-runs-on-twice.md) (what a start, a
completed step and a correlated message report) and [0017](0017-actualisation-in-two-steps.md) (the record step's
report carries an `ARCHIVE` activity).

## Context

care-management moves from api-service-operaton to this service's errand events endpoint
([0006](0006-errand-events-from-care-management.md)). The endpoint answers 202 without a body, so care-management
has no other way to learn the instance id, where the process stands or that it ended. Support Management has the same
need with pw-alkt and gets it from process reports (`PUT .../errands/{errandId}/processes/{processInstanceId}`).
Earlier this service reported nothing.

## Decision

- Report through care-management's `ErrandProcessReport`, which has the shape of Support Management's that pw-alkt
  reports through.
- Status only: `processStatus` (RUNNING, WAITING, RETRYING, FAILED or COMPLETED), the current activity, the external
  task and the error. A worker reports RUNNING when it has taken a task, before the step runs; a failing step reports
  RETRYING while retries remain and FAILED for the incident. No activity log, no phases (the
  models have none) and no reconciliation job.
- Work out COMPLETED in code. After a completed step or a correlated message, an instance the engine no longer runs
  has ended. The models stay as they are, with no reporting step.
- No awaiting signals. `PaymentDecisionReceived` and `ErrandWithdrawn` come from care-management's own actions, so
  they count as internal, like pw-alkt's `errandUpdated`. `awaitingSignals` is always empty. (Amended by 0008:
  the report has no `awaitingSignals` any more.)
- No `errandVersion` and no `started`: care-management has no errand version yet.
- A report that fails is logged and dropped, as in pw-alkt. It never fails a step or an event.

## Consequences

- care-management takes the errand's process instance id from the first report.
- care-management's signal endpoint has nothing to accept until a model gets a step a caseworker signals. (Amended
  by 0008: care-management has dropped the signal endpoint.)
- Without reconciliation a lost report stays lost until the next one, and a process that ends while the report fails
  never shows COMPLETED.
- A timer wait has no message subscription, so the last report stays RUNNING at the step before it.
- An activity log, phases or reconciliation can come later on top of the same call.

