# Messaging

api-service-messaging. This service uses it for one thing: posting an alert to Slack when a step raises an incident.

## Used by

`FailureHandler` sends the alert for every worker, once the engine has been told about the incident and FAILED has
been reported to care-management. See [operaton/external-tasks.md](../operaton/external-tasks.md#when-a-worker-fails).

## Calls

|              Call              |                                Purpose                                |
|--------------------------------|-----------------------------------------------------------------------|
| `POST /{municipalityId}/slack` | Posts one message with the configured token to the configured channel |

The message names the municipality, namespace, process and step, the errand and the process instance, and ends with
the incident's text, which carries the attempt and the request id:

```
[2281][DRAKEL][rakel-ekonomiskt-bistand] Incident in external_task_update_errand for errand <errandId> (process instance <id>): <text>. Attempt 4 of 4, x-request-id <id>
```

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

