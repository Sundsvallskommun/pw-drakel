# To do: care-management

## Generate the draft call from care-management's contract

`CareManagementClient` calls `PUT …/financial-assistance/{errandId}/actualisation` with the hand-written record
`ActualisationRecord`. care-management's contract does not have it yet, see
[integrations/care-management.md](../integrations/care-management.md#draft-contract). Until it has, the record step
works only against WireMock.

Done when `src/main/resources/integrations/care-management.yaml` is copied from a care-management contract with the
call, the record is replaced by the generated model, and the Draft mark is gone from the documentation.

## Offer a start again on a failed process

This service gives a step on an incident a new attempt on an `UPDATE` with subtype `PROCESS`
([adr/0016](../adr/0016-start-again-retries-the-stuck-step.md)). care-management has built the action,
`POST …/errands/{errandId}/processes/retry`, which sends the event once the errand's newest process is reported
FAILED, but it is not merged or deployed, and the Draken frontend does not offer it yet. Done when a caseworker can
start a failed process again from Draken.
