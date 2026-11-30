# Architecture

pw-drakel will run the BPMN processes behind financial assistance (ekonomiskt bistånd) errands. It is the
counterpart of pw-alkt, which does the same for alcohol and tobacco permits.

TODO: the code is still the template-camunda starting point. It has the demo process
`src/main/resources/processmodels/template-process.bpmn`, the worker `MyWorker` and the start and update endpoints of
`ProcessResource`. Replace this note with the real components as they are built.

TODO: confirm the intended flow, taken from pw-alkt and not yet in this code. Support Management owns the errand and
sends errand events to this service. The service starts and correlates processes in the process engine under its own
tenant, and its workers read and write the errand in Support Management and call other services. Name the engine
(the template uses Camunda, pw-alkt uses Operaton), the tenant and the namespace.

## Layers

|    Layer     |          Package           |                                   Role                                   |
|--------------|----------------------------|--------------------------------------------------------------------------|
| API          | `api`                      | REST resources and the public model                                      |
| Service      | `service`                  | Starts and updates process instances                                     |
| Workers      | `businesslogic/worker`     | One external task worker per BPMN topic                                  |
| Handlers     | `businesslogic/handler`    | What a worker does when its task fails                                   |
| Integration  | `integration`              | One package per external system, the process engine included             |

The packages sit under `src/main/java/se/sundsvall/workflow/`. TODO: the template's package name; update when the
service gets its own.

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
