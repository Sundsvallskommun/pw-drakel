# Deployment

How the BPMN models reach the Operaton engine, and how the DMN decisions do. Decided in
[adr/0001](../adr/0001-bpmn-in-repository-dmn-in-modeler.md) and [adr/0002](../adr/0002-tenant-drakel.md).

## BPMN, at startup

`TenantAwareAutoDeployment` runs when the service starts. For each entry in `process-engine.deployment.processes` it
looks up the files that match the entry's patterns and sends each one to the engine with `POST deployment/create`:

|       Part        |                                               Value                                               |
|-------------------|---------------------------------------------------------------------------------------------------|
| Tenant            | The entry's `tenant`, `DRAKEL`                                                                    |
| Deployment name   | `<name> (<tenant>) - <file>`, such as `Drakel processes (DRAKEL) - rakel-ekonomiskt-bistand.bpmn` |
| Deployment source | The file name                                                                                     |
| Flags             | `deploy-changed-only` and duplicate filtering on                                                  |

Each file is a deployment of its own. With the two flags on, the engine compares the file with the last deployment
of the same name in the tenant:

- An unchanged file creates nothing.
- A changed file creates a new version of its process definition.

New instances start on the latest version in the tenant. Instances already running stay on the version they started
on. Nothing migrates them.

A deployment that fails stops the service at startup, and so does an engine that does not answer. The service never
runs workers against models it could not deploy.

`process-engine.deployment.autoDeployEnabled: false` deploys nothing. The junit profile sets it.

## DMN, from the modeler

The decision tables are not deployed from this repository. The business edits them in the modeler, which publishes
them straight to the engine. The contract each decision must meet, what its callers send in and read out, is in
[dmn/](../dmn/).

`TenantAwareAutoDeployment` is pw-alkt's, unchanged, and it deploys every `.dmn` and `.form` on the classpath when an
entry leaves the pattern out. Our entry therefore sets `dmnResourcePattern` and `formResourcePattern` to
`classpath*:processmodels/*.dmn` and `*.form`, and `processmodels/` must hold no such file. A `.dmn` put there is
deployed at the next start.

The callers evaluate a decision by key, in its latest version, without naming a tenant. So:

- A key must exist in one tenant only.
- Removing a decision from a file and publishing again does not remove it from the engine. The older deployment keeps
  it as the latest version of that key.

TODO: find out whether the modeler can publish under tenant `DRAKEL`. Until it can, the decisions are published
without a tenant.

## The client

`OperatonClient` is a Feign client to `/engine-rest` with one call, `deploy`, and models generated from
`src/main/resources/integrations/operaton-openapi.json`, the same specification pw-alkt uses. How it authenticates is
in [authentication.md](authentication.md).

- `OperatonConfiguration` keeps a 400 from the engine as a 400. Its comment speaks of correlation and Support
  Management; both are pw-alkt's, and this service does not correlate yet.
- A client error (4xx) does not count against the `operaton` circuit breaker. The circuit breaker does not take
  effect at all, since AspectJ is not on the classpath. That is as in pw-alkt, by decision.

## Code and configuration

- `src/main/java/se/sundsvall/drakel/integration/operaton/deployment/TenantAwareAutoDeployment.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/OperatonClient.java`
- `process-engine.deployment`, `integration.operaton` and the `operaton` circuit breaker in `application.yaml`. What
  each key means is in the root README.

