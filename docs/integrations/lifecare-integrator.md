# Lifecare integrator

api-service-lifecare-integrator. Reads and writes Lifecare FamilyCare, keyed on party ids. This service calls it for
the Lifecare work the process owns ([adr/0009](../adr/0009-process-steps-call-lifecare.md)).

## Used by

|           Worker            |           Topic           |                              What it does                               |                            Writes                             |
|-----------------------------|---------------------------|-------------------------------------------------------------------------|---------------------------------------------------------------|
| `CheckPaymentStatusWorker`  | `CheckPaymentStatusTask`  | Reads whether the errand's Lifecare payments are paid                   | `paymentEffectuated`, `paymentStatusDetail`, `paymentOverdue` |
| `CreateActualisationWorker` | `CreateActualisationTask` | Creates the errand's actualisation and archives the application onto it | `actualisationId`                                             |

The workers go through `PaymentStatusService` and `ActualisationService`, which go through
`LifecareIntegratorIntegration` and `CareManagementIntegration`.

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
  come from care-management's errand or from what the step found for that errand, never from a process variable.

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

`ActualisationService` reproduces what care-management's `actualisation` did. Lifecare cannot delete an
actualisation, so a retry must never create a second one.

1. An `ACTUALISATION` decision on the errand whose value is an id: that id is the answer, and nothing is called in
   Lifecare.
2. Read the errand. The intake date is the Swedish day of its `created`, else the first of the application month. A
   `data.applicationType` of `NEW` is a new application.
3. `POST …/actualisation-request` to care-management. A 409 means an earlier attempt got this far.
4. The caseworker, best effort: the applicant's services from `lifecare.actualisation.caseworkerLookbackMonths` before
   the intake date to it, of which the open one (no end date, or an end date on or after the intake date) that names
   a caseworker and started last. That name, trimmed and in any case, is looked up among `lifecare.actualisation.usersLimit` users,
   skipping disabled ones. A lookup that fails creates the actualisation without a caseworker.
5. Read the proposal and assemble the actualisation: type (`newApplicationType` for a new application, else `type`),
   reason and from-who from that type's own lists, organisation, the first specify type when the type requires one,
   the first named working status when it requires one, and for anything but a new application the first service of
   an accepted type, else the first such investigation. A configured name the proposal lacks falls back to the first
   offered entry and is logged as a warning.
6. After a 409 in step 3: the applicant's actualisations on the intake date of that type, less those care-management
   says another errand holds (`GET …/actualisations/{actualisationId}/errand`, one call per candidate). One is adopted
   instead of creating; several raise an incident for a person to resolve; none means nothing was created. Then, or
   without a 409, a proposal without any type raises an incident, and otherwise the actualisation is created.
7. Archive, best effort: the errand's first `CASE_DATA` attachment as `<errandNumber>_ansokan.pdf` ("Ansökan
   ekonomiskt bistånd <errandNumber>") and its `GENERATED` `sammanstallning.pdf` as `<errandNumber>_bilagor.pdf`
   ("Bilagor till ansökan <errandNumber>"), document and sender type `1`, sender `Draken`. A failure is noted, not
   thrown: the actualisation exists by then.
8. Record, in this order: the service the actualisation is linked to, when it has one; the caseworker as the errand's
   `assignedUserId`, when found: the user's network id, or the Lifecare user id when the network id is blank; last the `ACTUALISATION` decision with the id, created by
   `drakel`. A 409 on the decision raises an incident. The decision is the last write, so a retry after a failure
   before it does the other writes again, which are idempotent, and a retry after it stops at step 1
   ([adr/0012](../adr/0012-write-order-in-the-lifecare-steps.md)).

A created actualisation is archived (7) before it is recorded (8), and the decision's description says that it was
created and how the archive went. An adopted one is recorded (8) before it is archived (7): a 409 on the decision then
stops the step before anything is uploaded onto an actualisation of another errand. Its description says only that
it was found, and the archive's outcome is logged.

