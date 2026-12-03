# 0008 No signal events

**Status:** accepted, 2026-12-01

## Context

[0006](0006-errand-events-from-care-management.md) gave the errand event a `SIGNAL` subtype with a `signalName`, so a
caseworker could step a process past a gate through care-management. No model has such a gate: the processes wait
only for `PaymentDecisionReceived` and `ErrandWithdrawn`, and both come from care-management's own `DECISION` and
`WITHDRAWN` events. care-management has dropped its signal endpoint and `awaitingSignals` from the process report,
and sends no signal events.

## Decision

- The errand event has no `SIGNAL` subtype and no `signalName`.
- A `SIGNAL` sent anyway is an unknown subtype, handled as any subtype this service does not know. With a running
  instance it is answered 202 and changes nothing. Without one it is treated as a start: it starts the process when it
  carries a `processKey` and `startAllowed` (care-management's flag that the event may start a process, see
  [operaton/process-instances.md](../operaton/process-instances.md#errand-events)), and is answered 202 without a
  start otherwise. A `signalName` in the body
  is ignored.

## Consequences

- A sender cannot correlate a message by name. Every message a model waits for has a subtype of its own, translated
  here.
- A model that gets a gate a caseworker steps past needs the subtype back, the translation in `ProcessService` and
  care-management's signal endpoint and `awaitingSignals`.

