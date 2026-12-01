# Care management

api-service-caremanagement. Owns the financial assistance errands, and makes every Lifecare read and write on their
behalf. The process reaches it through this service's workers.

## Used by

|              Worker              |             Topic              |                                What it does                                |                            Writes                             |
|----------------------------------|--------------------------------|----------------------------------------------------------------------------|---------------------------------------------------------------|
| `UpdateErrandWorker`             | `UpdateErrandTask`             | Patches the errand with the fields the step sets                           | –                                                             |
| `CreateActualisationWorker`      | `CreateActualisationTask`      | Creates the errand's actualisation in Lifecare                             | `actualisationId`, when care-management answers one           |
| `CheckPaymentStatusWorker`       | `CheckPaymentStatusTask`       | Reads whether the errand's Lifecare payments have gone out                 | `paymentEffectuated`, `paymentStatusDetail`, `paymentOverdue` |
| `CreateErrandNotificationWorker` | `CreateErrandNotificationTask` | Notifies the errand's caseworker                                           | –                                                             |
| `PrepareIncomeBasisWorker`       | `PrepareIncomeBasisTask`       | Reads the household, and posts the income basis to the calculation prepare | `ssbtekError`                                                 |

The steps that run them are listed per process in [processes/](../processes/).

The workers go through `ErrandService`, `FinancialAssistanceService` or `IncomeBasisService`, which go through
`CareManagementIntegration`.

`ProcessReportService` reports each process's state to care-management. `AbstractTaskWorker`, `FailureHandler` and
`ProcessService` call it, see Process reports under Behaviour worth knowing.

## Calls

|                                               Call                                                |                             Purpose                              |
|---------------------------------------------------------------------------------------------------|------------------------------------------------------------------|
| `GET /{municipalityId}/{namespace}/errands/{errandId}`                                            | Read the errand's caseworker before notifying                    |
| `PATCH /{municipalityId}/{namespace}/errands/{errandId}`                                          | Update an errand                                                 |
| `POST /{municipalityId}/{namespace}/errands/{errandId}/notifications`                             | Notify a caseworker                                              |
| `POST /{municipalityId}/{namespace}/errands/financial-assistance/actualisation`                   | Create the actualisation in Lifecare                             |
| `POST /{municipalityId}/{namespace}/errands/financial-assistance/payment-status`                  | Read the payment status in Lifecare                              |
| `GET /{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/household-identifiers` | Read the personal numbers of the household before reading SSBTEK |
| `POST /{municipalityId}/{namespace}/errands/financial-assistance/calculation/prepare`             | Post the classified incomes, warnings and day-check facts        |
| `PUT /{municipalityId}/{namespace}/errands/{errandId}/processes/{processInstanceId}`              | Report the state of a process instance                           |

## Authentication

OAuth2 client credentials, registration `care-management`. Every call carries `X-Sent-By: pw-drakel;
type=processEngine`, which care-management records as the actor in the errand's event log.

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/caremanagement/CareManagementClient.java`, models generated
  from `src/main/resources/integrations/care-management.yaml`, care-management's own contract baseline
  (`api-service-caremanagement/src/integration-test/resources/api/openapi.yaml`), copied verbatim. The copy is taken
  from care-management's branch `pw-drakel`, which adds the process report
  (`PUT .../errands/{errandId}/processes/{processInstanceId}` and `ErrandProcessReport`); replace it when that branch
  changes the contract.
- Configuration: `integration.care-management`, the `care-management` OAuth2 registration and circuit breaker in
  `application.yaml`. What each key means is in the root README.

## Behaviour worth knowing

- Every worker needs `municipalityId` and `namespace`. A variable a worker needs that is missing, blank or not a
  string, and an optional one that is not a string, raise an incident at once, without calling care-management.
- The errand: `UpdateErrandTask` and `CreateActualisationTask` need `errandId`. `CheckPaymentStatusTask` and
  `CreateErrandNotificationTask` take `errandId` when the step maps it, and the process's business key otherwise.
- `UpdateErrandTask` patches each of `title`, `status`, `description`, `priority`, `reporterUserId` and
  `assignedUserId` that the step sets as a process variable, and nothing else. api-service-operaton's
  `update-errand` also took `category`, `type`, `contactReason` and `contactReasonDescription`; care-management's
  patch has no such fields.
- `CreateActualisationTask` needs `applicant` and `applicationMonth` as well. care-management records the
  actualisation on the errand and answers the one already recorded rather than creating a second, so a retry creates
  nothing new in Lifecare. That works only with the errand's id, which is why the step requires it.
- `CheckPaymentStatusTask` needs `applicant` and `applicationMonth`, makes no payment (Draken registers it), and writes
  `false`, `""` and `false` when care-management answers without a body. `paymentStatusDetail` is one of
  care-management's own status texts, with counts and months only. The step only reads, but holds the same long lock
  as the writing steps: the reports before and after it and its call together outlive the client's default lock.
- `CreateErrandNotificationTask` needs `notificationDescription`; `notificationContent` is optional and
  `notificationSubType` is `SYSTEM` unless the step sets one of care-management's subtypes (another value raises an
  incident at once). The caseworker is the errand's `assignedUserId`, read when the step runs, so a reassignment while
  the process waited is followed. An errand without a caseworker raises an incident at once. The notification is sent
  as created by `Rakel`, as it was from api-service-operaton. Description and content are process variables kept in
  the engine's history, so a model must put no personal data or case content in them.
- `PrepareIncomeBasisTask` is described with its other integration in [financial-aid.md](financial-aid.md). The
  household is read on every run and never becomes a process variable.
- A client error (4xx) from care-management raises an incident at once: a retry would get the same answer. The
  incident names the errand and the status, not care-management's text, see `FailureDescription`. A server error,
  including care-management's 502 when Lifecare fails, or a timeout is retried, see
  [operaton/external-tasks.md](../operaton/external-tasks.md#when-a-worker-fails).
- A client error does not count against the `care-management` circuit breaker.

### Process reports

The errand events endpoint answers 202 without a body, so care-management learns that a process started, where it
stands and that it ended only from these reports ([adr/0007](../adr/0007-report-process-state-to-care-management.md)).
A report is care-management's `ErrandProcessReport`, the same shape as Support Management's, with `processService` = `pw-drakel`, `processKey`,
`processStatus`, `currentActivityId`, `currentActivityName` (the element's name in the model), `externalTaskId` and
`error`. The instance id is in the path only. A worker's report goes to the errand of the process's business key
(`CareManagementMapper.toReportTarget`), which is the errand id in every model; an instance care-management started
through api-service-operaton has `errandId` only as an input of its steps. A report from `ProcessService` goes to the
errand of the event.

|                          Moment                          | `processStatus` | `currentActivityId` | `externalTaskId` |
|----------------------------------------------------------|-----------------|---------------------|------------------|
| After a start, the instance waits for a message          | `WAITING`       | the catch event     | –                |
| After a start, the instance went on to a step or a timer | `RUNNING`       | –                   | –                |
| A worker took a task, before the step runs               | `RUNNING`       | the task's          | the task         |
| A worker completed the task, and the instance has ended  | `COMPLETED`     | –                   | the task         |
| A worker completed the task, and the instance now waits  | `WAITING`       | the catch event     | –                |
| A worker completed the task, and the instance runs on    | `RUNNING`       | the task's          | the task         |
| A step failed with retries left                          | `RETRYING`      | the task's          | the task         |
| A step failed for good, an incident                      | `FAILED`        | the task's          | the task         |
| A correlated message ended the instance                  | `COMPLETED`     | –                   | –                |
| A correlated message left the instance waiting again     | `WAITING`       | the catch event     | –                |

- A failure carries `error.code` `RETRY` or `INCIDENT` and `error.message` the failure text the engine gets, see
  [operaton/external-tasks.md](../operaton/external-tasks.md#when-a-worker-fails).
- COMPLETED is worked out in code: an instance the engine no longer has a runtime row for has ended. No model step
  reports it.
- A wait state is a message subscription. `ErrandWithdrawn` listens wherever the instance stands, so it never counts
  as one. A timer is no wait state, so an instance on `wait_payment` or on `daily_retry` alone stays RUNNING at the
  step before it.
- `awaitingSignals` and `activities` are always empty. `PaymentDecisionReceived` and `ErrandWithdrawn` come from
  care-management's own actions, so neither is a signal a caseworker sends. `errandVersion` and `started` are never
  set.
- A step that runs on to the next step or a timer reports RUNNING at itself once more after its completion.
  care-management holds a step as working until its task reports a second time, and warns of concurrent tasks when the
  next step reports first. A correlated message that leads on to a step reports nothing; the step reports RUNNING
  itself. `DELETE` reports nothing.
- A report that fails, at care-management or while reading the engine, is logged at error level and dropped. It never
  fails the step or the event. Nothing sends it again, so care-management shows the previous state until the next
  report.

