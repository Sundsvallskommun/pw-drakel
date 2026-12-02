# 0004 Processes are started and steered through this service

**Status:** accepted, 2026-11-30. The open question on retries is settled in
[0006](0006-errand-events-from-care-management.md): they stay with care-management.

## Context

api-service-caremanagement starts the financial assistance processes, correlates their messages and ends them,
through api-service-operaton. That API takes no tenant, so a start can only find a definition whose key exists in one
tenant, and it cannot say which tenant to start in.

pw-alkt works the other way: Support Management sends errand events to pw-alkt, and pw-alkt alone talks to the engine
for its tenant.

## Decision

- api-service-caremanagement sends errand events to this service. This service starts, correlates and ends the
  processes, in tenant `DRAKEL`.
- This service talks to the engine's own REST API, `/engine-rest`, for everything: deployment, start, messages,
  reads and the external tasks. It does not use api-service-operaton's API.

## Consequences

- This service gets an API for errand events. Its contract is designed with api-service-caremanagement and replaces
  that service's direct process calls: start at creation, the restart of failed starts, `PaymentDecisionReceived`,
  `ErrandWithdrawn`, the client-requested messages and the check for a running process.
- api-service-caremanagement's message retry queue and start retry either move here or stay there, calling this
  service instead of the engine. Decided when the event API is designed.
- A start names the tenant, so the old definitions without a tenant no longer block a start. They still go, since
  nothing will use them.
- api-service-caremanagement still evaluates the DMN decisions through api-service-operaton, without a tenant. A
  decision key must therefore exist in one tenant only: when the decisions are published under `DRAKEL`, the copies
  without a tenant must be removed in the same change.

