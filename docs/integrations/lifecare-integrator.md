# Lifecare integrator

api-service-lifecare-integrator. Reads and writes Lifecare FamilyCare, keyed on party ids. This service calls it for
the Lifecare work the process owns ([adr/0009](../adr/0009-process-steps-call-lifecare.md)).

## Used by

No worker calls it yet.

## Calls

|                                 Call                                  |                                                  Purpose                                                   |
|-----------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------|
| `GET /{municipalityId}/payments?partyId&from&to`                      | The person's payments in a window                                                                          |
| `GET /{municipalityId}/services?partyId&from&to`                      | The person's services (insatser) in a window                                                               |
| `GET /{municipalityId}/users?limit`                                   | The caseworker directory                                                                                   |
| `GET /{municipalityId}/actualisations?partyId&from&to`                | The person's actualisations in a window                                                                    |
| `GET /{municipalityId}/actualisations/proposal?partyId`               | The code lists an actualisation for the person is assembled from                                           |
| `POST /{municipalityId}/actualisations`                               | Create an actualisation                                                                                    |
| `POST /{municipalityId}/actualisations/{actualisationId}/attachments` | Bind a PDF to an actualisation, as multipart (`documentType`, `senderType`, `title`, `senderName`, `file`) |

Only the first page of a listing is read.

## Authentication

OAuth2 client credentials, registration `lifecare-integrator`. Every call carries `X-Sent-By: pw-drakel;
type=processEngine` and the errand it is made for in `X-Errand-Id`, so the integrator can log the access against the
errand. The integrator reads neither header yet, see [todo/lifecare-integrator.md](../todo/lifecare-integrator.md).

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/lifecareintegrator/LifecareIntegratorClient.java`, models
  generated from `src/main/resources/integrations/lifecare-integrator.yaml`, the integrator's
  `src/main/resources/openapi.yaml` copied verbatim from its branch `refactor` at commit `6cfe9c3`.
- `LifecareIntegratorIntegration` wraps the client; `ByteArrayMultipartFile` carries a PDF read from care-management
  as the file part.
- Configuration: `integration.lifecare-integrator`, the `lifecare-integrator` OAuth2 registration and circuit breaker
  in `application.yaml`. What each key means is in the root README.

## Behaviour worth knowing

- A client error (4xx) raises an incident at once: a retry would get the same answer. The incident names the errand
  and the status, not the integrator's text, see `FailureDescription`.
- An answer without the body a call needs, or a created actualisation without an id, is a 502 and is retried, as is a
  server error or a timeout.
- The read timeout is 90 seconds: an attachment upload onto an actualisation has taken about 40.
- A client error does not count against the `lifecare-integrator` circuit breaker.

