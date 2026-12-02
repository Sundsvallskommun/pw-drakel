# 0006 The errand events care-management sends

**Status:** accepted, 2026-12-01. Amended by [0008](0008-no-signal-events.md): the `SIGNAL` subtype is gone.

## Context

[0004](0004-processes-started-through-this-service.md) moved starting and steering the processes from
api-service-caremanagement to this service, through an API for errand events. pw-alkt's event endpoint is the
pattern, but three things differ here. The models read the applicant and the application period at start, which
pw-alkt's processes look up themselves. The renewal waits for the decision only between two runs of the income step,
so a decision can arrive while no step waits for it. care-management already has a start retry job and a message
retry queue.

## Decision

- The event is pw-alkt's `ErrandEvent`, with `startVariables` (party ids, application month, SSBTEK window) for a
  start and `decision` for a decision. care-management keeps working out the start variables; no personal number is
  sent.
- care-management describes what happened to the errand (`DECISION`, `WITHDRAWN`, `SIGNAL`; amended by 0008: `SIGNAL` is
  gone). This service owns the
  models' message names and translates.
- Retries stay with the sender, as in pw-alkt: this service has no database. A start finds a running instance first
  and starts nothing then, so a start can be delivered again.
- A message no step waits for answers 409, not pw-alkt's 202, so care-management's queue delivers it again.

## Consequences

- care-management's start retry job and message queue call this endpoint instead of the engine, and its check for
  running processes goes.
- A start without the variables its model reads is refused with 400 instead of failing inside the process.
- A message for a step that never comes back stays in care-management's queue until it gives up.

