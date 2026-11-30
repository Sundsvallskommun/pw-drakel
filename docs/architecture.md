# Architecture

pw-drakel will run the BPMN processes behind financial assistance (ekonomiskt bistånd) errands. It is the
counterpart of pw-alkt, which does the same for alcohol and tobacco permits.

Today the service is an external task client against Operaton's `/engine-rest` and a base class for workers. It has
no REST endpoints, deploys no process models and runs no workers yet.

The intended flow, decided but not yet in this code: api-service-caremanagement owns the errand and sends errand
events to this service. The service deploys its models, starts and correlates processes in tenant `DRAKEL` through
the engine's `/engine-rest`, and its workers read and write the errand in api-service-caremanagement. See
[adr/0002](adr/0002-tenant-drakel.md), [adr/0004](adr/0004-processes-started-through-this-service.md) and
[adr/0005](adr/0005-oauth2-to-the-engine.md).

## Layers

|    Layer    |         Package         |                                        Role                                        |
|-------------|-------------------------|------------------------------------------------------------------------------------|
| Workers     | `businesslogic/worker`  | `AbstractTaskWorker`, the base of every external task worker, one worker per topic |
| Handlers    | `businesslogic/handler` | `FailureHandler`, what the engine is told when a worker fails                      |
| Exceptions  | `exception`             | The exceptions a worker throws to pick a failure path                              |
| Integration | `integration/operaton`  | Configuration of the external task client against Operaton                         |

The packages sit under `src/main/java/se/sundsvall/drakel/`.

## When a worker fails

`AbstractTaskWorker` runs each task under the request id in the process variable `requestId`, or a new one when the
process has none. A worker returns the variables to complete the task with. What it throws decides what happens:

|    The worker throws    |                                                                                           What the engine is told                                                                                            |
|-------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `StepSkippedException`  | The BPMN error `step_skipped` with the exception's message. A boundary event in the model takes the process past the step                                                                                    |
| `NonRetryableException` | A failure with no retries left, so the engine raises an incident at once                                                                                                                                     |
| Any other exception     | A failure with one retry fewer. The first failure leaves `camunda.worker.max.retries` minus one, and the engine waits `camunda.worker.retry.timeout` before the next run. At 0 the engine raises an incident |

With the defaults a task runs three times, ten seconds apart, before it becomes an incident. The failure message is
the incident's text in the engine: the exception's message, the attempt number and the request id, such as
`party not found. Attempt 2 of 3, x-request-id 0b6c2f6e-4c9d-4f7a-9a43-1f0e2d8b7c51`. The service logs an incident at
error level and sends no alert.

When the engine answers that the task is gone at completion, because the process was cancelled or another worker
took the task after the lock ran out, the worker logs it and does nothing more.

The client backs off only after a failed fetch, exponentially, as configured under `camunda.bpm.client.backoff`.

## DMN decisions

The BPMN models live in this repository. The DMN decisions are edited in the modeler and published straight to the
engine, so nothing in this repository builds or tests them. [dmn/](dmn/) states what each decision must take in and
give back. These rules hold for every decision:

- **Code evaluates the decisions, not the models.** No BPMN model has a business rule task. The callers are
  api-service-caremanagement and the `prepare-income-basis` worker, which runs in api-service-operaton today.
- **A decision is found by key, in its latest version.** The callers name no tenant, so a key must exist in one
  tenant only. The decisions belong in tenant `DRAKEL`, as the processes do. A key that is renamed or removed breaks
  its callers. Removing a decision from a file and publishing again does not remove it from the engine: the older
  deployment keeps it as the latest version of that key.
- **Every decision has hit policy `FIRST`, and the callers read the first row only.** Under `COLLECT` or `RULE ORDER`
  the other rows are ignored. Under `UNIQUE` or `ANY` overlapping rules make the evaluation fail.
- **Every table should end with a catch-all row.** What a caller does with an empty result differs from decision to
  decision, and is listed under each.
- **Input and output names are matched exactly.** A missing output column reaches the caller as `null` without a
  warning.
- **A boolean output must have type `boolean`.** The callers count only a real `true`. A string `"true"` never warns.
- **A numeric output must be a plain number.** The callers parse it with `new BigDecimal(value.toString())`. A value
  such as `"12%"` fails.
- **Strings are compared exactly, case and spelling included.** SSBTEK benefit names reach the tables as SSBTEK
  sends them, so a table row must use SSBTEK's spelling.
- **Expressions are FEEL**, the engine's default. No file sets `expressionLanguage`.

