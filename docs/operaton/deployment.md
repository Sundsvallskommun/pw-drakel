# Deployment

How the BPMN models reach the Operaton engine, and how the DMN decisions do. Decided in
[adr/0001](../adr/0001-bpmn-in-repository-dmn-in-modeler.md) and [adr/0002](../adr/0002-tenant-drakel.md).

## BPMN, at startup

`TenantAwareAutoDeployment` runs when the service starts. For each entry in `process-engine.deployment.processes` it
looks up the files that match the entry's patterns and sends each one to the engine with `POST deployment/create`:

|       Part        |                                                     Value                                                     |
|-------------------|---------------------------------------------------------------------------------------------------------------|
| Tenant            | The entry's `tenant`, `DRAKEL`                                                                                |
| Deployment name   | `<name> (<tenant>) - <file>`, such as `Drakel processes (DRAKEL) - rakel-ekonomiskt-bistand-ateransokan.bpmn` |
| Deployment source | The file name                                                                                                 |
| Flags             | `deploy-changed-only` and duplicate filtering on                                                              |

Each file is a deployment of its own. With the two flags on, the engine compares the file with the last deployment
of the same name in the tenant:

- An unchanged file creates nothing.
- A changed file creates a new version of its process definition.

New instances start on the latest version in the tenant. Instances already running stay on the version they started
on. Nothing migrates them.

A process given a new key, or a model file given a new name, is a new process definition. Nothing removes the old
one, and its running instances go on: the workers fetch by topic, not by key, and report the old key to
care-management. An errand event finds instances by the key it carries, so an event with the new key never reaches
an instance of the old one, and a start finds no running instance and starts another. Instances of the old key are
finished or deleted when the key changes.

A deployment that fails stops the service at startup, and so does an engine that does not answer. The service never
runs workers against models it could not deploy.

`process-engine.deployment.autoDeployEnabled: false` deploys nothing. The junit profile sets it.

The models are the three in `src/main/resources/processmodels/`, one per process in [processes/](../processes/).
Two of them, the new and the supplementary application, have the same keys as definitions deployed without a tenant
in the Drakel engine today. care-management
starts by key without a tenant, which works only while a key exists in one tenant, so those definitions must be gone
before the first deployment there, see [todo/deploy.md](../todo/deploy.md).

## DMN, from the modeler

The decision tables are not deployed from this repository. The business edits them in the modeler, which publishes
them straight to the engine. The contract each decision must meet, what its callers send in and read out, is in
[dmn/](../dmn/).

`TenantAwareAutoDeployment` is pw-alkt's, unchanged, and it deploys every `.dmn` and `.form` on the classpath when an
entry leaves the pattern out. Our entry therefore sets `dmnResourcePattern` and `formResourcePattern` to
`classpath*:processmodels/*.dmn` and `*.form`, and `processmodels/` must hold no such file. A `.dmn` put there is
deployed at the next start.

This service evaluates its two decisions by key in tenant `DRAKEL`, in their latest version there. What the step does
when one is missing there is under each decision in [dmn/](../dmn/). careM evaluates the others by key without naming
a tenant, in their latest version. So:

- `Decision_inkomstRalista` and `Decision_ssbtekSvarKvalitet` must be published under `DRAKEL` for the income step
  to work. Today every decision is published without a tenant, `DRAKEL` is the target. Until they are, every run of `PrepareIncomeBasisTask` that has an income to classify ends in an incident, and every a-kassa answer
  counts as unverifiable, see [todo/deploy.md](../todo/deploy.md).
- A key must exist in one tenant only, or careM's evaluation without a tenant fails.
- Removing a decision from a file and publishing again does not remove it from the engine. The older deployment keeps
  it as the latest version of that key.

TODO: find out whether the modeler can publish under tenant `DRAKEL`.

## The client

`OperatonClient` is a Feign client to `/engine-rest`. Here it deploys with `deploy` and evaluates with
`evaluateDecision`; the calls on process instances are in [process-instances.md](process-instances.md). Its models
are generated from `src/main/resources/integrations/operaton-openapi.json`, the same specification pw-alkt uses.
How it authenticates is in [authentication.md](authentication.md).

- `OperatonIntegration.evaluateDecision` sends every input with its type. Untyped, the engine would guess a JSON
  number's type from how it is written, so `855` and `855.5` would reach a table as different types. A `BigDecimal`
  goes as `Double`, since the REST API has no decimal type and the engine cannot read a JSON-serialised object
  without a JSON data format. FEEL turns the double back into a decimal through its shortest text form, so an amount
  with up to about 15 significant digits, every amount in kronor and öre, reaches the table exactly: `855.10` compares
  as `855.1`. An amount with more precision would not. `DecisionEvaluationIT` checks this against the engine. The
  engine's 404 for a key the tenant lacks reaches it as no answer, and it throws a `NonRetryableException`. A 400
  does the same; any other refusal is thrown to be retried.

- `OperatonConfiguration` keeps a 400 from the engine as a 400, so a message no step waits for can be answered as a
  conflict, see [process-instances.md](process-instances.md#when-the-engine-refuses).

- A client error (4xx) does not count against the `operaton` circuit breaker. The circuit breaker does not take
  effect at all, since AspectJ is not on the classpath. That is as in pw-alkt, by decision.

## Code and configuration

- `src/main/java/se/sundsvall/drakel/integration/operaton/deployment/TenantAwareAutoDeployment.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/OperatonClient.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/OperatonIntegration.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/mapper/OperatonMapper.java`
- `process-engine.deployment`, `integration.operaton` and the `operaton` circuit breaker in `application.yaml`. What
  each key means is in the root README.

