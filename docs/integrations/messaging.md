# Messaging

api-service-messaging. This service uses it for one thing: posting an alert to Slack when a step raises an incident.

## Used by

`FailureHandler` sends the alert for every worker, once the engine has been told about the incident and FAILED has
been reported to care-management. See [operaton/external-tasks.md](../operaton/external-tasks.md#when-a-worker-fails).

## Calls

|              Call              |                                Purpose                                |
|--------------------------------|-----------------------------------------------------------------------|
| `POST /{municipalityId}/slack` | Posts one message with the configured token to the configured channel |

The message has one fact per line, the errand near the top, and ends with the incident's text quoted unchanged, as
the engine, care-management and the log hold it, so it can be searched for:

```
Incident in rakel-ekonomiskt-bistand-nyansokan
Errand: 5b1c9e0a-7d3f-4c11-9a2e-0f6b8d2c4e17
Step: Read the payment status
Municipality 2281, namespace FINANCIAL_ASSISTANCE, process instance 3f2a6c1e-…
> ServerProblem 502 from lifecare-integrator (remote 503 Service Unavailable). Attempt 4 of 4, x-request-id 0b6c2f6e-…
```

- Errand: the `errandId` variable, else the process's business key, else `unknown`.
- Step: its name in the BPMN model, or its activity id when the name cannot be read.

## Authentication

OAuth2 client credentials, registration `messaging`. Each call carries `X-Sent-By` and `X-Request-Group-Id` with the
step's request id.

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/messaging/MessagingClient.java`, called through
  `MessagingIntegration`. Only `SlackRequest` is generated from `src/main/resources/integrations/messaging.yaml`.
- Configuration: `integration.messaging`, the `messaging` OAuth2 registration and circuit breaker in
  `application.yaml`. The Slack token and channel are under `integration.messaging.slack`. What each key means is in
  the root README.

## Behaviour worth knowing

- Only an incident alerts. A failure that will be retried, and a task that turns out to be gone, do not.
- The alert is best effort. A failed call is logged at error level and changes nothing for the incident or the
  report to care-management.

