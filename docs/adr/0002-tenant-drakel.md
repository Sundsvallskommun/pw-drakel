# 0002 Tenant DRAKEL

**Status:** accepted, 2026-11-30. Amended by [0004](0004-processes-started-through-this-service.md): this service,
not api-service-caremanagement, starts and correlates the processes, and names the tenant when it starts one, so the
definitions without a tenant no longer block a start (they still go). A message is correlated to its instance by
instance id, without a tenant.

## Context

The Operaton engine is shared by several services. Each process service deploys under a tenant of its own: pw-alkt
under `ALKT`, pw-paratransit under `PARATRANSIT`. The financial assistance processes and decisions were deployed
without a tenant, so their keys, such as `rakel-ekonomiskt-bistand` and `Decision_hyra`, were global in the engine.

api-service-caremanagement starts processes, correlates messages and evaluates decisions through
api-service-operaton, whose API takes no tenant. The engine then looks a key up across all tenants.

## Decision

The processes deploy under tenant `DRAKEL`. The decisions are published under `DRAKEL` too, provided the modeler can
publish under a tenant.

## Consequences

- A start or an evaluation without a tenant works only while its key exists in one tenant. The definitions with the
  same keys deployed without a tenant must be deleted from the engine before this service deploys its own. (Amended by
  0004: this service starts by key in `DRAKEL`, so the definitions without a tenant no longer block its start; they
  still go, since care-management starts them through api-service-operaton until it sends errand events.)
- A message correlated without a tenant reaches the waiting instance in any tenant, so correlation needs no change.
  (Amended by 0004: this service correlates each message to its instance by instance id, without a tenant.)
- The tenant does not keep other workers away from this service's tasks: api-service-operaton's workers fetch from
  every tenant. This service's topics need names of their own.
- `DRAKEL` differs from the namespace `FINANCIAL_ASSISTANCE` that api-service-caremanagement files the errands under.
  Code that passes one on as the other has it wrong.
- TODO: confirm that the modeler can publish under a tenant. Until it can, the decisions stay without one and their
  keys stay global.
- TODO: confirm in Operaton the behaviour assumed here from Camunda 7, for a start, an evaluation and a correlation
  without a tenant.

