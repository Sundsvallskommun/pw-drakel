# Lifecare integrator

api-service-lifecare-integrator. Reads and writes Lifecare FamilyCare, keyed on party ids. This service calls it for
the Lifecare work the process owns ([adr/0009](../adr/0009-process-steps-call-lifecare.md)).

## Used by

|           Worker            |           Topic           |                     What it does                      |                                       Writes                                       |
|-----------------------------|---------------------------|-------------------------------------------------------|------------------------------------------------------------------------------------|
| `CheckPaymentStatusWorker`  | `CheckPaymentStatusTask`  | Reads whether the errand's Lifecare payments are paid | `paymentEffectuated`, `paymentStatusDetail`, `paymentOverdue`                      |
| `CreateActualisationWorker` | `CreateActualisationTask` | Creates the errand's actualisation                    | `actualisationId`, `actualisationCreated`, `lifecareServiceId`, `caseworkerUserId` |
| `RecordActualisationWorker` | `RecordActualisationTask` | Archives the application onto the actualisation       | –                                                                                  |

The workers go through `PaymentStatusService` and `ActualisationService`, which go through
`LifecareIntegratorIntegration` and `CareManagementIntegration`.

## Calls

|                                 Call                                  |                                                  Purpose                                                   |
|-----------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------|
| `GET /{municipalityId}/payments?partyId&from&to`                      | The person's payments in a window                                                                          |
| `GET /{municipalityId}/services?partyId&from&to`                      | The person's services (insatser) in a window                                                               |
| `GET /{municipalityId}/users?limit`                                   | The caseworker directory                                                                                   |
| `GET /{municipalityId}/actualisations/proposal?partyId`               | The code lists an actualisation for the person is assembled from                                           |
| `POST /{municipalityId}/actualisations`                               | Create an actualisation                                                                                    |
| `POST /{municipalityId}/actualisations/{actualisationId}/attachments` | Bind a PDF to an actualisation, as multipart (`documentType`, `senderType`, `title`, `senderName`, `file`) |

Only the first page of a listing is read.

## Authentication

OAuth2 client credentials, registration `lifecare-integrator`. Every call carries `X-Sent-By: pw-drakel;
type=processEngine` and the errand it is made for in `X-Reference`, so the integrator can log the access against the
errand. care-management sends its errand in the same header, so both log under one reference. The integrator's access
log is not deployed yet, see [todo/lifecare-integrator.md](../todo/lifecare-integrator.md).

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
- A client error does not count against the `lifecare-integrator` circuit breaker, which takes no effect at all, see
  the root README.
- Three lookups are best effort and never fail the step: the payment status's lookup of the errand's service, and
  the actualisation's caseworker lookup and archive, see below.
- The person is always the process's `applicant` party id. Lifecare's keys (service, payment and actualisation ids)
  come from care-management's errand or from what the step found for that errand. The one exception is the record
  step, which takes the actualisation, its service and the caseworker from the variables the create step wrote
  ([adr/0017](../adr/0017-actualisation-in-two-steps.md)).

### Payment status

`PaymentStatusService` reproduces what care-management's `payment-status` did:

1. Read the errand from care-management: its `lifecarePaymentIds` and `lifecareServiceId`.
2. The deadline is three working days (`WorkingDayCalendar`) after the decision day. Each `PAYMENT` decision on the
   errand gives a day, its `decisionDate` or, without one, the Swedish date of its `created`. The decision day is the
   earliest of these, and today when there is none. `paymentOverdue` is true from the day after the deadline, while
   unpaid ([adr/0011](../adr/0011-payment-deadline-computed-here.md)).
3. Read the applicant's payments from the first day of the month before the application month up to the last day of
   the application month, or up to today's date one month on when that is later. The window runs ahead of today
   because a payment registered for a coming pay day is dated ahead.
4. With linked payment ids: paid when Lifecare gives each a pay date.
5. Without: the errand's service id, or else the applicant's open financial assistance service from the actualisation
   proposal (the first service of a type that `lifecare.actualisation.type` accepts), which is then set on the errand.
   A Lifecare lookup that fails counts as no service, and the next run tries again; setting the service on the errand
   is no lookup, so care-management refusing it raises an incident and a server error is retried. Then the payments
   on that service whose concerned month holds `yyyy-MM`, less those care-management's claims call says another
   errand holds. When none remain, there is no payment for the month. When the rest are all paid they are linked to
   the errand in one call. The step then reads the errand again. If its linked ids now include one it did not just
   link, such as one the caseworker linked while the step ran, every linked id must have a pay date among the
   payments read in step 3, as in step 4. Otherwise the errand is paid.

`paymentStatusDetail` is one of the texts in `PaymentStatusService`, with counts and months only, and empty once paid:

|                  Case                   |                                     Detail                                      |
|-----------------------------------------|---------------------------------------------------------------------------------|
| No service                              | `Ärendets insats i Lifecare är okänd – utbetalningen kan inte kontrolleras`     |
| No payment on the service for the month | `Ingen utbetalning för <yyyy-MM> hittas på ärendets insats i Lifecare ännu`     |
| Some on the service unpaid              | `<n> av <m> utbetalningar på ärendets insats är inte utbetalda i Lifecare ännu` |
| Some linked unpaid                      | `<n> av <m> kopplade utbetalningar är inte utbetalda i Lifecare ännu`           |

### Actualisation

`ActualisationService` reproduces what care-management's `actualisation` did, in two steps
([adr/0017](../adr/0017-actualisation-in-two-steps.md)). The create step (`CreateActualisationTask`):

1. An `ACTUALISATION` decision on the errand whose value is an id: that id is the answer, `actualisationCreated` is
   false, and nothing is called in Lifecare. The model then skips the record step.
2. Read the errand. The intake date is the Swedish day of its `created`, else the first of the application month. A
   `data.applicationType` of `NEW` is a new application.
3. The caseworker, best effort: the applicant's services from `lifecare.actualisation.caseworkerLookbackMonths` before
   the intake date to it, of which the open one (no end date, or an end date on or after the intake date) that names
   a caseworker and started last. That name, trimmed and in any case, is looked up among `lifecare.actualisation.usersLimit` users,
   skipping disabled ones. A lookup that fails creates the actualisation without a caseworker.
4. Read the proposal and assemble the actualisation: type (`newApplicationType` for a new application, else `type`),
   reason and from-who from that type's own lists, organisation, the first specify type when the type requires one,
   the first named working status when it requires one, and for anything but a new application the first service of
   an accepted type, else the first such investigation. A configured name the proposal lacks falls back to the first
   offered entry and is logged as a warning. A proposal without any type raises an incident.
5. Create the actualisation. The step completes with `actualisationId`, `actualisationCreated` true,
   `lifecareServiceId` (the service the actualisation is linked to, or none) and `caseworkerUserId` (the user's network
   id, or the Lifecare user id when the network id is blank, or none). A failed create counts as not done and is
   retried like any failure, so a create that timed out in Lifecare but went through leaves a second actualisation.

The record step (`RecordActualisationTask`):

1. `PUT …/actualisation` to care-management with the id, service and caseworker from the create step. care-management
   records them in one transaction and changes nothing on a repeat. A 409 raises an incident: the errand holds
   another actualisation, or another errand holds this one.
2. Archive, best effort: the errand's first `CASE_DATA` attachment as `<errandNumber>_ansokan.pdf` ("Ansökan
   ekonomiskt bistånd <errandNumber>") and its `GENERATED` `sammanstallning.pdf` as `<errandNumber>_bilagor.pdf`
   ("Bilagor till ansökan <errandNumber>"), document and sender type `1`, sender `Draken`. A failure does not fail the
   step, since Lifecare has no idempotent upload and a retry would upload the documents again. The outcome goes to
   care-management as an `ARCHIVE` activity in the step's report: INFO when archived or when there was nothing to
   archive, WARN with the exception type when it failed.

