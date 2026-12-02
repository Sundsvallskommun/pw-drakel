# Care management

api-service-caremanagement. Owns the financial assistance errands and keeps what the process found in Lifecare on
them. The process reaches it through this service's workers. The payment status and the actualisation call Lifecare
through [lifecare-integrator](lifecare-integrator.md) and report back here
([adr/0009](../adr/0009-process-steps-call-lifecare.md)); the income basis still reaches Lifecare through
care-management's calculation prepare.

## Used by

|              Worker              |             Topic              |                                                                                      What it does                                                                                       |                            Writes                             |
|----------------------------------|--------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------|
| `UpdateErrandWorker`             | `UpdateErrandTask`             | Patches the errand with the fields the step sets                                                                                                                                        | –                                                             |
| `CreateActualisationWorker`      | `CreateActualisationTask`      | Reads the errand, its decisions and attachments, marks the actualisation request, asks who holds an actualisation it might adopt, and records the actualisation, service and caseworker | `actualisationId`                                             |
| `CheckPaymentStatusWorker`       | `CheckPaymentStatusTask`       | Reads the errand's Lifecare service, payment ids, payment decision and payment claims, and writes back the service and the payments it found paid                                       | `paymentEffectuated`, `paymentStatusDetail`, `paymentOverdue` |
| `CreateErrandNotificationWorker` | `CreateErrandNotificationTask` | Notifies the errand's caseworker                                                                                                                                                        | –                                                             |
| `PrepareIncomeBasisWorker`       | `PrepareIncomeBasisTask`       | Reads the household, and posts the income basis to the calculation prepare                                                                                                              | `ssbtekError`                                                 |

The steps that run them are listed per process in [processes/](../processes/).

The workers go through `ErrandService`, `ActualisationService`, `PaymentStatusService` or `IncomeBasisService`,
which go through `CareManagementIntegration`.

`ProcessReportService` reports each process's state to care-management. `AbstractTaskWorker`, `FailureHandler` and
`ProcessService` call it, see Process reports under Behaviour worth knowing.

## Calls

|                                                   Call                                                   |                                           Purpose                                           |
|----------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------|
| `GET /{municipalityId}/{namespace}/errands/{errandId}`                                                   | Read the errand's caseworker before notifying                                               |
| `PATCH /{municipalityId}/{namespace}/errands/{errandId}`                                                 | Update an errand                                                                            |
| `POST /{municipalityId}/{namespace}/errands/{errandId}/notifications`                                    | Notify a caseworker                                                                         |
| `GET /{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/household-identifiers`        | Read the personal numbers of the household before reading SSBTEK                            |
| `POST /{municipalityId}/{namespace}/errands/financial-assistance/calculation/prepare`                    | Post the classified incomes, warnings and day-check facts                                   |
| `PUT /{municipalityId}/{namespace}/errands/{errandId}/processes/{processInstanceId}`                     | Report the state of a process instance                                                      |
| `GET /{municipalityId}/{namespace}/errands/financial-assistance/{errandId}`                              | Read the errand's Lifecare service, payment ids, application type, number and creation time |
| `GET /{municipalityId}/{namespace}/errands/{errandId}/decisions`                                         | Read the errand's decisions                                                                 |
| `POST /{municipalityId}/{namespace}/errands/{errandId}/decisions`                                        | Record a decision on the errand                                                             |
| `GET /{municipalityId}/{namespace}/errands/{errandId}/attachments`                                       | List the errand's attachments                                                               |
| `GET /{municipalityId}/{namespace}/errands/{errandId}/attachments/{attachmentId}/file`                   | Read an attachment's content                                                                |
| `PUT /{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/lifecare/service`             | Draft: set the errand's Lifecare service id                                                 |
| `POST /{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/lifecare/payments/claims`    | Draft: ask which of the given Lifecare payments another errand holds                        |
| `PUT /{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/lifecare/payments`            | Draft: link Lifecare payments to the errand, the whole list at once                         |
| `GET /{municipalityId}/{namespace}/errands/financial-assistance/actualisations/{actualisationId}/errand` | Draft: ask which errand holds a Lifecare actualisation                                      |
| `POST /{municipalityId}/{namespace}/errands/financial-assistance/{errandId}/actualisation-request`       | Draft: mark that an actualisation is about to be created                                    |

### Draft contract

care-management's contract has none of the calls marked Draft yet, and its `POST …/decisions` does not yet answer 409
for an actualisation another errand holds. This service calls them as care-management is expected to build them, with
hand-written request and answer records in `integration/caremanagement/model/`
([todo/care-management.md](../todo/care-management.md)):

|                      Call                       |             Body             |                                                              Answers                                                               |
|-------------------------------------------------|------------------------------|------------------------------------------------------------------------------------------------------------------------------------|
| `PUT …/lifecare/service`                        | `{"serviceId": 7700}`        | 204, `lifecareServiceId` set                                                                                                       |
| `POST …/lifecare/payments/claims`               | `{"paymentIds": ["1", "2"]}` | 200 `{"claimedElsewhere": ["2"]}`, the ids of the list another errand holds. Links nothing                                         |
| `PUT …/lifecare/payments`                       | `{"paymentIds": ["1"]}`      | 204 once the whole list is linked, also when already linked to this errand; 409 and nothing linked when another errand holds an id |
| `GET …/actualisations/{actualisationId}/errand` | none                         | 200 `{"errandId": "…"}`, the errand whose `ACTUALISATION` decision holds the id; 404 when none does                                |
| `POST …/actualisation-request`                  | none                         | 201 the first time; 409 when an earlier attempt marked the errand                                                                  |
| `POST …/decisions`, type `ACTUALISATION`        | the decision                 | 409 when another errand already holds the actualisation id                                                                         |

The payment status step asks for the claims before it counts the unpaid payments, and links all its payments in one
call once they are paid. A 409 on that call means another errand linked one of them in between; it is let through
and the step retried, and the retry asks for the claims again. The actualisation step asks who holds each
actualisation it might adopt, see [lifecare-integrator.md](lifecare-integrator.md#actualisation).

## Authentication

OAuth2 client credentials, registration `care-management`. Every call carries `X-Sent-By: pw-drakel;
type=processEngine`, which care-management records as the actor in the errand's event log.

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/caremanagement/CareManagementClient.java`, models generated
  from `src/main/resources/integrations/care-management.yaml`, care-management's own contract baseline
  (`api-service-caremanagement/src/integration-test/resources/api/openapi.yaml`), copied verbatim. The copy is taken
  from care-management's branch `pw-drakel` at commit `8dd67385`, which has the process report
  (`PUT .../errands/{errandId}/processes/{processInstanceId}` and `ErrandProcessReport`) and no process signals;
  replace it when that branch changes the contract.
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
- `CreateActualisationTask` needs `applicant` and `applicationMonth` (`yyyy-MM`) as well. It records the
  actualisation on the errand as a `Decision(ACTUALISATION)` and answers one already recorded rather than creating a
  second, so a retry creates nothing new in Lifecare. That works only with the errand's id, which is why the step
  requires it. How it works is in [lifecare-integrator.md](lifecare-integrator.md#actualisation).
- `CheckPaymentStatusTask` needs `applicant` and `applicationMonth` (`yyyy-MM`; another form raises an incident at
  once) and makes no payment (Draken registers it). How it reads Lifecare is in
  [lifecare-integrator.md](lifecare-integrator.md#payment-status). Its lock is the 20 minutes every worker takes,
  see [operaton/external-tasks.md](../operaton/external-tasks.md#locks).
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
- A client error does not count against the `care-management` circuit breaker, which takes no effect at all, see the
  root README.
- A 409 and a 404 keep their status through the error decoder, so the calls that expect one can tell it from another
  refusal. Anywhere else they raise an incident like any client error.

### Process reports

The errand events endpoint answers 202 without a body, so care-management learns that a process started, where it
stands and that it ended only from these reports ([adr/0007](../adr/0007-report-process-state-to-care-management.md)).
A report is care-management's `ErrandProcessReport`, the same shape as Support Management's, with `processService` = `pw-drakel`, `processKey`,
`processStatus`, `currentActivityId`, `currentActivityName` (the element's name in the model), `externalTaskId` and
`error`. The instance id is in the path only. A worker's report goes to the errand of the process's business key
(`CareManagementMapper.toReportTarget`). That is the errand id, since this service starts every instance its workers
run on the errand id. A report from `ProcessService` goes to the errand of the event.

|                          Moment                          | `processStatus` | `currentActivityId` | `externalTaskId` |
|----------------------------------------------------------|-----------------|---------------------|------------------|
| After a start, the instance waits for a message          | `WAITING`       | the catch event     | –                |
| A worker took a task, before the step runs               | `RUNNING`       | the task's          | the task         |
| A worker completed the task, and the instance has ended  | `COMPLETED`     | –                   | the task         |
| A worker completed the task, and the instance now waits  | `WAITING`       | the catch event     | –                |
| A worker completed the task, and the instance runs on    | `RUNNING`       | the task's          | the task         |
| A step failed with retries left                          | `RETRYING`      | the task's          | the task         |
| A step failed for good, an incident                      | `FAILED`        | the task's          | the task         |
| A correlated message ended the instance                  | `COMPLETED`     | –                   | –                |
| A correlated message left the instance waiting again     | `WAITING`       | the catch event     | –                |
| A worker found its task gone, and the instance has ended | `COMPLETED`     | –                   | the task         |
| A worker found its task gone, and the instance now waits | `WAITING`       | the catch event     | –                |

- A failure carries `error.code` `RETRY` or `INCIDENT` and `error.message` the failure text the engine gets, see
  [operaton/external-tasks.md](../operaton/external-tasks.md#when-a-worker-fails).
- COMPLETED is worked out in code: an instance the engine no longer has a runtime row for has ended. No model step
  reports it.
- A wait state is a message subscription. `ErrandWithdrawn` listens wherever the instance stands, so it never counts
  as one. A timer is no wait state, so an instance on `wait_payment` or on `daily_retry` alone stays RUNNING at the
  step before it.
- `activities` is always empty. `errandVersion` and `started` are never set. The report has no `awaitingSignals`;
  care-management's contract dropped it ([adr/0008](../adr/0008-no-signal-events.md)).
- A step that runs on to the next step or a timer reports RUNNING at itself once more after its completion
  ([adr/0013](../adr/0013-report-a-step-that-runs-on-twice.md)).
  care-management holds a step as working until its task reports a second time, and warns of concurrent tasks when the
  next step reports first. A start or a correlated message that leads on to a step reports nothing; the step reports
  RUNNING itself. So does a worker that found its task gone while the instance runs on. `DELETE` reports nothing, and
  neither does a start whose instance was deleted as a duplicate.
- A report that fails, at care-management or while reading the engine, is logged at error level and dropped. It never
  fails the step or the event. Nothing sends it again, so care-management shows the previous state until the next
  report.

