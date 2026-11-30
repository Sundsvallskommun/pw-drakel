# Operaton

The shared Operaton engine, through its own REST API, `/engine-rest`. This service deploys its BPMN models there and
runs the external tasks of the processes in tenant `DRAKEL`.

## Used by

- `TenantAwareAutoDeployment`, at startup, to deploy the models. See [architecture.md](architecture.md).
- The external task client, which fetches and completes the workers' tasks. `TenantAwareSubscriptions` scopes every
  subscription to tenant `DRAKEL`. See [architecture.md](architecture.md#when-a-worker-fails).

## Calls

|           Call           |                Purpose                 |
|--------------------------|----------------------------------------|
| `POST deployment/create` | Deploy one model file under its tenant |

The external task client's own calls (fetch and lock, complete, failure, BPMN error) are made by the Camunda client
library, not by `OperatonClient`.

## Authentication

OAuth2 client credentials, registration `operaton`, on both clients: `OperatonConfiguration` for `OperatonClient`,
and `OperatonExternalTaskAuthInterceptor` for every request of the external task client. The engine on its internal
host ignores the token, but the service fetches one anyway, so the same configuration works behind WSO2. See
[adr/0005](adr/0005-oauth2-to-the-engine.md).

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/operaton/OperatonClient.java`, models generated from
  `src/main/resources/integrations/operaton-openapi.json` (the same specification as pw-alkt's).
- Deployment: `src/main/java/se/sundsvall/drakel/integration/operaton/deployment/TenantAwareAutoDeployment.java`.
- Tenant filter: `src/main/java/se/sundsvall/drakel/integration/operaton/TenantAwareSubscriptions.java`.
- Token on external tasks:
  `src/main/java/se/sundsvall/drakel/integration/operaton/configuration/OperatonExternalTaskClientConfiguration.java`.
- Configuration: `integration.operaton`, `process-engine.deployment`, the `operaton` OAuth2 registration and circuit
  breaker in `application.yaml`. What each key means is in the root README.

## Behaviour worth knowing

- Each file is a deployment of its own, named `<name> (<tenant>) - <file>`, with `deploy-changed-only` and duplicate
  filtering. A file that has not changed since the last deployment of that name creates no new version.
- A deployment that fails stops the service at startup. So does an engine that does not answer.
- The code deploys every `.dmn` and `.form` on the classpath when a pattern is left out, as pw-alkt's does. Both
  patterns therefore point at `processmodels/`, which holds no such file. DMN is published from the modeler, see
  [adr/0001](adr/0001-bpmn-in-repository-dmn-in-modeler.md). A `.dmn` put there would be deployed.
- `OperatonConfiguration` keeps a 400 from the engine as a 400, and its comment speaks of correlation and Support
  Management. Both are pw-alkt's; this service does not correlate yet.
- The tenant filter keeps this service's workers to tasks in `DRAKEL`. It does not keep other workers away:
  api-service-operaton's workers fetch from every tenant, so this service's topics have names of their own, see
  [adr/0003](adr/0003-own-workers-and-topic-names.md).
- Every external task request fetches a new token, since WSO2 can reject a token before it expires and the client never
  sees the 401. A token that cannot be fetched fails the request with an error naming the registration.
- A client error (4xx) does not count against the `operaton` circuit breaker. The circuit breaker does not take effect,
  since AspectJ is not on the classpath. That is as in pw-alkt, by decision.

