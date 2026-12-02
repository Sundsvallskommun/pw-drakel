# Architecture

pw-drakel will run the BPMN processes behind financial assistance (ekonomiskt bistånd) errands. It is the
counterpart of pw-alkt, which does the same for alcohol and tobacco permits.

Today the service deploys the three financial assistance processes in `processmodels/` under tenant `DRAKEL` at
startup, see [processes/](processes/): [renewal](processes/rakel-ekonomiskt-bistand.md),
[new application](processes/rakel-ekonomiskt-bistand-nyansokan.md) and
[supplementary application](processes/rakel-ekonomiskt-bistand-tillaggsansokan.md). It is an external task client
against Operaton's `/engine-rest`, and its five workers run their steps: they update an errand, create its
actualisation, check its payments, notify its caseworker and prepare its income basis, through
api-service-caremanagement, for the income basis api-service-financial-aid, and for the actualisation and the
payments api-service-lifecare-integrator ([adr/0009](adr/0009-process-steps-call-lifecare.md)), see
[integrations/care-management.md](integrations/care-management.md),
[integrations/financial-aid.md](integrations/financial-aid.md) and
[integrations/lifecare-integrator.md](integrations/lifecare-integrator.md). How it uses Operaton is in [operaton/](operaton/):
[deployment](operaton/deployment.md), [authentication](operaton/authentication.md),
[external tasks](operaton/external-tasks.md), where also what happens when a worker fails, and
[process instances](operaton/process-instances.md).

api-service-caremanagement owns the errand and sends errand events to this service, which starts, steers and ends the
processes in tenant `DRAKEL` ([adr/0004](adr/0004-processes-started-through-this-service.md),
[adr/0006](adr/0006-errand-events-from-care-management.md)). Until care-management sends them, it still starts the
processes and sends their messages itself, through api-service-operaton.

The service reports each process's state back to care-management: after a start, when a step runs, completes or
fails, and after a correlated message. A report that fails is dropped and never fails the step or the event, see
[integrations/care-management.md](integrations/care-management.md#process-reports) and
[adr/0007](adr/0007-report-process-state-to-care-management.md).

## Endpoints

|                          Endpoint                          |                                                         What it does to a process                                                          |
|------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------|
| `POST /{municipalityId}/{namespace}/process/errand-events` | Starts, correlates or deletes, by the event, see [operaton/process-instances.md](operaton/process-instances.md#errand-events). Answers 202 |

## Layers

|     Layer     |             Package              |                                                                    Role                                                                    |
|---------------|----------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------|
| API           | `api`                            | `ProcessResource`, the errand event endpoint, and its models                                                                               |
| Workers       | `businesslogic/worker`           | `AbstractTaskWorker`, the base of every external task worker, one worker per topic, such as `UpdateErrandWorker`                           |
| Service       | `service`                        | What a step or an event does, between the worker or endpoint and the integrations, such as `ErrandService` and `ProcessService`            |
| Service       | `service`                        | `ProcessReportService`, the process state reports to care-management                                                                       |
| Rules         | `service/incomerules`            | Reading incomes out of SSBTEK and classifying them with the DMN decisions, for `IncomeBasisService`                                        |
| Calendar      | `service/calendar`               | `WorkingDayCalendar`, the municipality's office days: no weekends, no helgdagar of lag (1989:253), no midsommar-, jul- or nyårsafton       |
| Handlers      | `businesslogic/handler`          | `FailureHandler`, what the engine is told when a worker fails                                                                              |
| Exceptions    | `exception`                      | The exceptions a worker throws to pick a failure path                                                                                      |
| Integration   | `integration/operaton`           | The Feign client to Operaton, the deployment of the models, DMN evaluation, the tenant filter on subscriptions and the external task token |
| Integration   | `integration/operaton`           | `ProcessModelCache`, the element names of the deployed models, read for the reports                                                        |
| Integration   | `integration/caremanagement`     | The Feign client to api-service-caremanagement, see [integrations/care-management.md](integrations/care-management.md)                     |
| Integration   | `integration/financialaid`       | The Feign client to api-service-financial-aid, see [integrations/financial-aid.md](integrations/financial-aid.md)                          |
| Integration   | `integration/lifecareintegrator` | The Feign client to api-service-lifecare-integrator, see [integrations/lifecare-integrator.md](integrations/lifecare-integrator.md)        |
| Configuration | `configuration`                  | `ClockConfiguration`, the clock in Swedish time that dates the payment deadline                                                            |
| Util          | `util`                           | `FailureDescription`, the text of a failure without other services' answers                                                                |

The packages sit under `src/main/java/se/sundsvall/drakel/`.

## DMN decisions

The BPMN models live in this repository. The DMN decisions are edited in the modeler and published straight to the
engine, so nothing in this repository builds or tests them. [dmn/](dmn/) states what each decision must take in and
give back. These rules hold for every decision:

- **Code evaluates the decisions, not the models.** No BPMN model has a business rule task. The callers are
  api-service-caremanagement and this service's `PrepareIncomeBasisTask`.
- **A decision is found by key, in its latest version.** This service names tenant `DRAKEL`; careM names no tenant,
  so a key must exist in one tenant only. The decisions belong in tenant `DRAKEL`, as the processes do. A key that is
  renamed or removed breaks its callers. Removing a decision from a file and publishing again does not remove it from
  the engine: the older deployment keeps it as the latest version of that key.
- **Every decision has hit policy `FIRST`, and the callers read the first row only.** Under `COLLECT` or `RULE ORDER`
  the other rows are ignored. Under `UNIQUE` or `ANY` overlapping rules make the evaluation fail.
- **Every table should end with a catch-all row.** What a caller does with an empty result differs from decision to
  decision, and is listed under each.
- **Input and output names are matched exactly.** A missing output column reaches the caller as `null` without a
  warning.
- **A boolean output must have type `boolean`.** The callers count only a real `true`. A string `"true"` never warns.
- **A number input is compared exactly to the öre.** It is sent as a double, and an amount in kronor and öre reaches
  the table as written, so a rule such as `<= 855.1` holds for `855.10` and not for `855.11`, see
  [operaton/deployment.md](operaton/deployment.md#the-client).
- **A numeric output must be a plain number.** The callers parse it with `new BigDecimal(value.toString())`. A value
  such as `"12%"` fails.
- **Strings are compared exactly, case and spelling included.** SSBTEK benefit names reach the tables as SSBTEK
  sends them, so a table row must use SSBTEK's spelling.
- **Expressions are FEEL**, the engine's default. No file sets `expressionLanguage`.

