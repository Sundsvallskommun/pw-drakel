# Process instances

How the service starts, steers and ends process instances in the engine. All of it happens in tenant `DRAKEL`, on the
errand id as business key.

## Calls

`OperatonIntegration` wraps these `OperatonClient` calls:

|          Method           |                                Engine call                                |                                                                          What it does                                                                          |
|---------------------------|---------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `findProcessInstances`    | `GET process-instance?businessKey&processDefinitionKey&tenantIdIn=DRAKEL` | The errand's running instances, of one process or of any                                                                                                       |
| `startProcess`            | `POST process-definition/key/{key}/tenant-id/DRAKEL/start`                | Starts on the errand with `municipalityId`, `namespace`, `errandId`, `requestId` and the start variables, all strings. A variable without a value is not set   |
| `correlateMessage`        | `POST message`                                                            | Correlates on the errand in `DRAKEL`, with the message's variables as strings. `ErrandWithdrawn` reaches every instance of the errand, every other message one |
| `deleteProcessInstance`   | `DELETE process-instance/{id}?failIfNotExists=false`                      | An instance already gone is no failure                                                                                                                         |
| `retryStuckExternalTasks` | `GET external-task?noRetriesLeft=true`, `PUT external-task/{id}/retries`  | Gives every external task of the instance without retries one more attempt                                                                                     |

## When the engine refuses

- A 400 on a find, start, delete or retry is a request this service built that the engine refused. It becomes a 502.
- A 400 on a correlation means no step waits for the message. It becomes a 409, which the sender can retry: in the
  renewal a decision can arrive while the income basis is prepared, and the decision's step waits once that is done.
- Any other client or server error goes through as it came.

## Code

- `src/main/java/se/sundsvall/drakel/integration/operaton/OperatonIntegration.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/mapper/OperatonMapper.java`

