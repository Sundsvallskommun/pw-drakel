# Lifecare integrator

api-service-lifecare-integrator. Reads and writes Lifecare FamilyCare, keyed on party ids. This service calls it for
the Lifecare work the process owns ([adr/0009](../adr/0009-process-steps-call-lifecare.md)).

## Used by

|           Worker           |          Topic           |                     What it does                      |                            Writes                             |
|----------------------------|--------------------------|-------------------------------------------------------|---------------------------------------------------------------|
| `CheckPaymentStatusWorker` | `CheckPaymentStatusTask` | Reads whether the errand's Lifecare payments are paid | `paymentEffectuated`, `paymentStatusDetail`, `paymentOverdue` |

The worker goes through `PaymentStatusService`, which goes through `LifecareIntegratorIntegration` and
`CareManagementIntegration`.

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
- The person is always the process's `applicant` party id. Lifecare's keys (service, payment and actualisation ids)
  come from care-management's errand or from what the step found for that errand, never from a process variable.

### Payment status

`PaymentStatusService` reproduces what care-management's `payment-status` did:

1. Read the errand from care-management: its `lifecarePaymentIds` and `lifecareServiceId`.
2. The deadline is three working days (`WorkingDayCalendar`) after the earliest `PAYMENT` decision's `decisionDate`,
   else the Swedish day it was recorded, else today. `paymentOverdue` is true from the day after, while unpaid.
3. Read the applicant's payments from the first day of the month before the application month to the later of the
   month's last day and a month past today.
4. With linked payment ids: paid when Lifecare gives each a pay date.
5. Without: the errand's service id, or else the applicant's open financial assistance service from the actualisation
   proposal (the first service of a type that `lifecare.actualisation.type` accepts), which is then set on the errand.
   A lookup that fails counts as no service, and the next run tries again. Then the payments on that service whose
   concerned month holds `yyyy-MM`. When they are all paid they are linked to the errand; those another errand holds
   are left out, and the errand is paid when any remain. A payment the caseworker linked meanwhile must be paid too.

`paymentStatusDetail` is one of the texts in `PaymentStatusService`, with counts and months only, and empty once paid:

|                  Case                   |                                     Detail                                      |
|-----------------------------------------|---------------------------------------------------------------------------------|
| No service                              | `Ärendets insats i Lifecare är okänd – utbetalningen kan inte kontrolleras`     |
| No payment on the service for the month | `Ingen utbetalning för <yyyy-MM> hittas på ärendets insats i Lifecare ännu`     |
| Some on the service unpaid              | `<n> av <m> utbetalningar på ärendets insats är inte utbetalda i Lifecare ännu` |
| Some linked unpaid                      | `<n> av <m> kopplade utbetalningar är inte utbetalda i Lifecare ännu`           |

care-management left out the payments another errand holds before it counted the unpaid ones. This service learns
which they are only when it links them, so an unpaid payment of another errand on the same service holds the errand
at not paid until that payment is paid too.

