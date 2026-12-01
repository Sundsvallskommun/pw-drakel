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

## Authentication

OAuth2 client credentials, registration `care-management`. Every call carries `X-Sent-By: pw-drakel;
type=processEngine`, which care-management records as the actor in the errand's event log.

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/caremanagement/CareManagementClient.java`, models generated
  from `src/main/resources/integrations/care-management.yaml`, care-management's own contract baseline
  (`api-service-caremanagement/src/integration-test/resources/api/openapi.yaml`). The process report
  (`PUT .../errands/{errandId}/processes/{processInstanceId}` and `ErrandProcessReport`, `ErrandProcess`,
  `ProcessError`, `ProcessActivity`, `ProcessSignal`) is not in that baseline yet: it is copied from Support
  Management's contract, which care-management follows, until care-management publishes its own.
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
  care-management's own status texts, with counts and months only. The client's default lock is used, since the step
  only reads.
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

