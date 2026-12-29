# To do: care-management

## Offer a start again on a failed process

This service gives a step on an incident a new attempt on an `UPDATE` with subtype `PROCESS`
([adr/0016](../adr/0016-start-again-retries-the-stuck-step.md)). care-management has built the action,
`POST …/errands/{errandId}/processes/retry`, which sends the event once the errand's newest process is reported
FAILED. It is merged but not known to be deployed, and the Draken frontend does not offer it yet. Done when a
caseworker can start a failed process again from Draken.
