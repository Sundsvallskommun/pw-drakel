# 0003 Own workers with topic names of their own

**Status:** accepted, 2026-11-30. Amended by [0017](0017-actualisation-in-two-steps.md), which adds a sixth topic,
`RecordActualisationTask`.

## Context

The financial assistance processes use five topics: `update-errand`, `create-actualisation`, `check-payment-status`,
`create-errand-notification` and `prepare-income-basis`. Their workers run in api-service-operaton, which also runs
workers for other services under the same topic names.

api-service-operaton's workers fetch tasks by topic without a tenant filter. A worker in this service that subscribes
to `update-errand` would compete with them for the same tasks, in tenant `DRAKEL` as well, and nothing would fail.

## Decision

- This service runs its own workers for all five topics.
- Its topics are named in PascalCase ending in `Task`, as in pw-alkt: `UpdateErrandTask`, `CreateActualisationTask`,
  `CheckPaymentStatusTask`, `CreateErrandNotificationTask`, `PrepareIncomeBasisTask`.
- Its workers subscribe in tenant `DRAKEL` only.

## Consequences

- No worker in api-service-operaton is named like ours, so the two never take each other's tasks, and the workers can
  be built here before the models use them. A new worker has nothing to fetch until a model in this repository names
  its topic.
- The BPMN models taken over from api-team-overlamning get the new topic names when they move here.
- api-service-operaton's financial assistance workers can go once no model uses their topics.

