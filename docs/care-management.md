# Care management

api-service-caremanagement. Owns the financial assistance errands. The process changes them through this
service's workers.

## Used by

|        Worker        |       Topic        |                   What it does                   |
|----------------------|--------------------|--------------------------------------------------|
| `UpdateErrandWorker` | `UpdateErrandTask` | Patches the errand with the fields the step sets |

The workers go through `ErrandService`, which goes through `CareManagementIntegration`.

## Calls

|                           Call                           |     Purpose      |
|----------------------------------------------------------|------------------|
| `PATCH /{municipalityId}/{namespace}/errands/{errandId}` | Update an errand |

## Authentication

OAuth2 client credentials, registration `care-management`. Every call carries `X-Sent-By: pw-drakel;
type=processEngine`, which care-management records as the actor in the errand's event log.

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/caremanagement/CareManagementClient.java`, models generated
  from `src/main/resources/integrations/care-management.yaml`, care-management's own contract baseline
  (`api-service-caremanagement/src/integration-test/resources/api/openapi.yaml`).
- Configuration: `integration.care-management`, the `care-management` OAuth2 registration and circuit breaker in
  `application.yaml`. What each key means is in the root README.

## Behaviour worth knowing

- `UpdateErrandTask` takes the errand from the process variables `municipalityId`, `namespace` and `errandId`. A
  missing one raises an incident at once, without calling care-management.
- The patch holds each of `title`, `status`, `description`, `priority`, `reporterUserId` and `assignedUserId` that the
  step sets as a process variable, and nothing else. A field whose value is not a string raises an incident at once.
  api-service-operaton's `update-errand` also took `category`, `type`, `contactReason` and
  `contactReasonDescription`; care-management's patch has no such fields.
- A client error (4xx) from care-management raises an incident at once: a retry would get the same answer. The
  incident names the errand and the status, not care-management's text, see `FailureDescription`. A server error or a
  timeout is retried, see [operaton/external-tasks.md](operaton/external-tasks.md#when-a-worker-fails).
- A client error does not count against the `care-management` circuit breaker.

