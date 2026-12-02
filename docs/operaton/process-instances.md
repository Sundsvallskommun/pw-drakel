# Process instances

How the service starts, steers and ends process instances in the engine. All of it happens in tenant `DRAKEL`, on the
errand id as business key.

## Errand events

`POST /{municipalityId}/{namespace}/process/errand-events` takes an `ErrandEvent` from api-service-caremanagement.
`ProcessService.handleErrandEvent` checks a `processKey` the event carries against the three processes, then looks
for the errand's running instances in `DRAKEL`, of that `processKey` when it has one, then:

|             Event             | Running instance |                                   What happens                                   |
|-------------------------------|------------------|----------------------------------------------------------------------------------|
| `DELETE`                      | any              | Every instance of the errand is deleted                                          |
| any other                     | none             | A start, when the event has a `processKey` and `startAllowed`. Otherwise nothing |
| `UPDATE`, subtype `DECISION`  | yes              | `PaymentDecisionReceived` with `paymentDecision` = the event's `decision`        |
| `UPDATE`, subtype `WITHDRAWN` | yes              | `ErrandWithdrawn`                                                                |
| `UPDATE`, subtype `ERRAND`    | yes              | No message: nothing in the models waits for one                                  |
| any other subtype             | yes              | Nothing; it answers 202. `SIGNAL` is one of these: no model waits for a signal   |

A message is correlated to each running instance found, one call per instance, so a withdrawal reaches every process
of the errand. A message one instance has no step waiting for answers 409, see below.

After an `UPDATE` with subtype `ERRAND` or `DECISION`, every external task of the instance without retries gets one
more attempt, so a caseworker who corrects the errand restarts a step that stood on an incident. The retry comes
before the message, so a decision that meets a step on an incident gives that step its attempt and then answers 409;
the sender delivers the decision again once the step has run. A failure of the retry is logged; the event goes on.

An event is refused:

|                                                       Cause                                                       |          Status           |
|-------------------------------------------------------------------------------------------------------------------|---------------------------|
| `eventId` blank; `errandId`, `applicant` or `coApplicant` not a UUID; `applicationMonth` not `yyyy-MM`            | 400                       |
| `eventType` is none of `CREATE`, `UPDATE`, `DELETE`                                                               | 400                       |
| `decision` is set and is none of `APPROVED`, `REJECTED`                                                           | 400                       |
| `processKey` is none of the three processes, on any event but `DELETE`                                            | 422, do not deliver again |
| On a start, `applicant` or `applicationMonth` missing; for `rakel-ekonomiskt-bistand` also `fromDate` or `toDate` | 400                       |
| `DECISION` without `decision`                                                                                     | 400                       |

An unknown `eventSubType` is no refusal; it answers 202, see the table above. `DELETE` ignores `processKey`.

A start that finds a running instance starts nothing, so the sender may deliver a start again. Two deliveries that
race can both find none and both start one, so after a start the errand's instances of that process are looked up
again. With more than one, the instance with the least id is kept and the others are deleted; both deliveries arrive
at the same one, and a start whose own instance was deleted reports nothing
([adr/0014](../adr/0014-resolve-duplicate-starts-afterwards.md)). The start variables are those the models
read, see [processes/](../processes/); an absent `coApplicant` is not set.

After a start, and after a message that reached an instance, `ProcessReportService` reports the instance's state to
care-management: WAITING at the message it now waits for, COMPLETED when a message ended it. An instance that went on
to a step reports nothing; the step's worker reports RUNNING. A delete reports nothing. What is sent is in
[integrations/care-management.md](../integrations/care-management.md#process-reports).

## Calls

`OperatonIntegration` wraps these `OperatonClient` calls:

|          Method           |                                Engine call                                |                                                                             What it does                                                                             |
|---------------------------|---------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `findProcessInstances`    | `GET process-instance?businessKey&processDefinitionKey&tenantIdIn=DRAKEL` | The errand's running instances, of one process or of any                                                                                                             |
| `findProcessInstance`     | `GET process-instance/{id}`                                               | The instance, or empty once it has ended. A report reads an ended instance as COMPLETED                                                                              |
| `findWaitState`           | `GET event-subscription?processInstanceId&eventType=message`              | The catch event the instance waits at, the first by activity id, leaving out `ErrandWithdrawn`. Empty when it waits for no message                                   |
| `getActivityName`         | `GET process-definition/{id}/xml`                                         | An element's name in the deployed model, read once per definition and kept by `ProcessModelCache`                                                                    |
| `startProcess`            | `POST process-definition/key/{key}/tenant-id/DRAKEL/start`                | Starts on the errand with `municipalityId`, `namespace`, `errandId`, `requestId` and the start variables, all strings. A variable without a value is not set         |
| `correlateMessage`        | `POST message`                                                            | Correlates to one instance (`processInstanceId`) of the errand, with the message's variables as strings. No tenant id: the engine refuses one next to an instance id |
| `deleteProcessInstance`   | `DELETE process-instance/{id}?failIfNotExists=false`                      | An instance already gone is no failure                                                                                                                               |
| `retryStuckExternalTasks` | `GET external-task?noRetriesLeft=true`, `PUT external-task/{id}/retries`  | Gives every external task of the instance without retries one more attempt                                                                                           |

## When the engine refuses

- A 400 on a find, start, delete or retry is a request this service built that the engine refused. It becomes a 502.
- A 404 on a start means the process is not deployed in `DRAKEL`. It becomes a 502,
  `Process '<key>' is not deployed in tenant DRAKEL`.
- A 400 on a correlation means no step waits for the message. It becomes a 409, which the sender can retry: in the
  renewal a decision can arrive while the income basis is prepared, and the decision's step waits once that is done.
- Any other client or server error goes through as it came.

## Code

- `src/main/java/se/sundsvall/drakel/api/ProcessResource.java`
- `src/main/java/se/sundsvall/drakel/service/ProcessService.java`
- `src/main/java/se/sundsvall/drakel/service/ProcessReportService.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/ProcessModelCache.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/OperatonIntegration.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/mapper/OperatonMapper.java`

