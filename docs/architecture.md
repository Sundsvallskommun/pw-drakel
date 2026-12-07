# Architecture

pw-drakel runs the BPMN processes behind financial assistance (ekonomiskt bistånd) errands. It is the counterpart
of pw-alkt, which does the same for alcohol and tobacco permits.

The service deploys the three financial assistance processes in `processmodels/` under tenant `DRAKEL` at
startup, see [processes/](processes/): [renewal](processes/rakel-ekonomiskt-bistand.md),
[new application](processes/rakel-ekonomiskt-bistand-nyansokan.md) and
[supplementary application](processes/rakel-ekonomiskt-bistand-tillaggsansokan.md). It is an external task client
against Operaton's `/engine-rest`, and its six workers run their steps: they update an errand, create and record its
actualisation, check its payments, notify its caseworker and prepare its income basis, through
api-service-caremanagement, for the income basis api-service-financial-aid, and for the actualisation and the
payments api-service-lifecare-integrator ([adr/0009](adr/0009-process-steps-call-lifecare.md)), see
[integrations/care-management.md](integrations/care-management.md),
[integrations/financial-aid.md](integrations/financial-aid.md) and
[integrations/lifecare-integrator.md](integrations/lifecare-integrator.md). A step that raises an incident alerts
Slack through api-service-messaging, see [integrations/messaging.md](integrations/messaging.md). How it uses Operaton is in [operaton/](operaton/):
[deployment](operaton/deployment.md), [authentication](operaton/authentication.md),
[external tasks](operaton/external-tasks.md), where also what happens when a worker fails, and
[process instances](operaton/process-instances.md).

api-service-caremanagement owns the errand and sends errand events to this service, which starts, steers and ends the
processes in tenant `DRAKEL` ([adr/0004](adr/0004-processes-started-through-this-service.md),
[adr/0006](adr/0006-errand-events-from-care-management.md)). care-management sends these events from its branch
`pw-drakel`. TODO: find out when that branch runs in Drakel. Until it does, care-management there still starts the
process definitions without a tenant and correlates their messages through api-service-operaton. This service never
sees those instances, since it fetches tasks in tenant `DRAKEL` only, see [todo/deploy.md](todo/deploy.md).

The service reports each process's state back to care-management: after a start, when a step runs, completes or
fails, after a correlated message, and when a worker finds its task gone. A report that fails is dropped and never fails the step or the event, see
[integrations/care-management.md](integrations/care-management.md#process-reports) and
[adr/0007](adr/0007-report-process-state-to-care-management.md).

## Endpoints

|                          Endpoint                          |                                                                                               What it does to a process                                                                                                |
|------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `POST /{municipalityId}/{namespace}/process/errand-events` | Starts, correlates or deletes, by the event, see [operaton/process-instances.md](operaton/process-instances.md#errand-events). Answers 202 when handled or ignored; the refusals (400, 409, 422, 502) are listed there |

## Layers

|     Layer     |              Package              |                                                                    Role                                                                    |
|---------------|-----------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------|
| API           | `api`                             | `ProcessResource`, the errand event endpoint, and its models                                                                               |
| Workers       | `businesslogic/worker`            | `AbstractTaskWorker`, the base of every external task worker, one worker per topic, such as `UpdateErrandWorker`                           |
| Service       | `service`                         | What a step or an event does, between the worker or endpoint and the integrations, such as `ErrandService` and `ProcessService`            |
| Service       | `service`                         | `ProcessReportService`, the process state reports to care-management                                                                       |
| Service       | `service/mapper`, `service/model` | `ActualisationMapper`, which assembles an actualisation from Lifecare's proposal, and the services' own records, such as `PaymentStatus`   |
| Rules         | `service/incomerules`             | Reading incomes out of SSBTEK and classifying them with the DMN decisions, for `IncomeBasisService`                                        |
| Calendar      | `service/calendar`                | `WorkingDayCalendar`, the municipality's office days: no weekends, no helgdagar of lag (1989:253), no midsommar-, jul- or nyårsafton       |
| Handlers      | `businesslogic/handler`           | `FailureHandler`, what the engine is told when a worker fails                                                                              |
| Exceptions    | `exception`                       | The exceptions a worker throws to pick a failure path                                                                                      |
| Integration   | `integration/operaton`            | The Feign client to Operaton, the deployment of the models, DMN evaluation, the tenant filter on subscriptions and the external task token |
| Integration   | `integration/operaton`            | `ProcessModelCache`, the element names of the deployed models, read for the reports                                                        |
| Integration   | `integration/caremanagement`      | The Feign client to api-service-caremanagement, see [integrations/care-management.md](integrations/care-management.md)                     |
| Integration   | `integration/financialaid`        | The Feign client to api-service-financial-aid, see [integrations/financial-aid.md](integrations/financial-aid.md)                          |
| Integration   | `integration/lifecareintegrator`  | The Feign client to api-service-lifecare-integrator, see [integrations/lifecare-integrator.md](integrations/lifecare-integrator.md)        |
| Configuration | `configuration`                   | `ClockConfiguration`, the clock in Swedish time that dates the payment deadline                                                            |
| Util          | `util`                            | `FailureDescription`, the text of a failure without other services' answers                                                                |

The packages sit under `src/main/java/se/sundsvall/drakel/`.

## Rules for every step

- **A failing step is retried, then an incident.** A worker that throws is retried after `camunda.worker.retry.timeout`
  and becomes an incident when its retries run out. One that throws `NonRetryableException` raises the incident at
  once. What the engine and care-management are told is in
  [operaton/external-tasks.md](operaton/external-tasks.md#when-a-worker-fails).
- **A client error raises an incident at once.** A 4xx from care-management or lifecare-integrator gets the same
  answer on every retry. A server error, a timeout, or an answer without the body the call needs (a 502 of our own) is
  retried. Two kinds of call differ: care-management's `PUT …/actualisation`, whose 409 names the conflict in the
  incident ([integrations/care-management.md](integrations/care-management.md#draft-contract)), and financial-aid,
  where a 401 or 403 is an incident and any other 4xx is retried and, on the last
  attempt, becomes a failed SSBTEK read instead of an incident
  ([integrations/financial-aid.md](integrations/financial-aid.md#behaviour-worth-knowing)).
- **Some Lifecare lookups never fail the step.** A few are best effort: a failure is logged and the step goes on
  without them, see [integrations/lifecare-integrator.md](integrations/lifecare-integrator.md#behaviour-worth-knowing).
- **A wrong process variable raises an incident at once.** A required variable that is missing, blank or not a string,
  an optional one that is not a string, and a month that is not `yyyy-MM` are wrong on every retry.
- **No personal number is a process variable.** The engine keeps every variable in its history. `PrepareIncomeBasisTask`
  reads the household's personal numbers from care-management on each run and sends them on only in calls.
- **No log line carries a personal number.** A failed step and a failed SSBTEK read are logged with the text
  `FailureDescription` builds, never with the exception: a client's message holds the URL it called, and a
  financial-aid URL holds the personal number. `FailureDescription` keeps this service's own messages, which carry ids
  only, and keeps only the status of another service's answer. The archive and caseworker lookups of the actualisation
  log the exception's class name. The few logs that keep the exception (a dropped report, a failed retry of stuck
  tasks, a model that could not be read) come from calls to care-management and the engine whose URLs carry ids only.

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

