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

|                                 Call                                  |                                                                 Purpose                                                                 |
|-----------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------|
| `GET /{municipalityId}/payments?partyId&from&to`                      | The person's payments in a window                                                                                                       |
| `POST /{municipalityId}/actualisations/intake`                        | Create an actualisation from catalogue names, with the caseworker of the person's open service                                          |
| `POST /{municipalityId}/actualisations/{actualisationId}/attachments` | Bind a PDF to one of the person's actualisations, as multipart (`partyId`, `documentType`, `senderType`, `title`, `senderName`, `file`) |

Only the first page of a listing is read.

## Authentication

OAuth2 client credentials, registration `lifecare-integrator`. Every call carries `X-Sent-By: pw-drakel;
type=processEngine` and the errand it is made for in `X-Reference`, so the integrator can log the access against the
errand. care-management sends its errand in the same header, so both log under one reference. The integrator's access
log is not deployed yet, see [todo/lifecare-integrator.md](../todo/lifecare-integrator.md).

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/lifecareintegrator/LifecareIntegratorClient.java`, models
  generated from `src/main/resources/integrations/lifecare-integrator.yaml`, the integrator's
  `src/main/resources/openapi.yaml` copied verbatim from its branch `feature/ownership-checks` at commit `913b4b2`,
  which is not merged or deployed yet, see [todo/lifecare-integrator.md](../todo/lifecare-integrator.md).
- `LifecareIntegratorIntegration` wraps the client; `ByteArrayMultipartFile` carries a PDF read from care-management
  as the file part.
- Configuration: `integration.lifecare-integrator`, the `lifecare-integrator` OAuth2 registration and circuit breaker
  in `application.yaml`. What each key means is in the root README.

## Behaviour worth knowing

- A client error (4xx) raises an incident at once: a retry would get the same answer. The incident names the errand
  and the status, not the integrator's text, see `FailureDescription`. The exception is a 422 on the intake, which
  means Lifecare's catalogue lacks one of the names sent: the incident names the four configured names instead.
- An answer without the body a call needs, or a created actualisation without an id, is a 502 and is retried, as is a
  server error or a timeout.
- The read timeout is 150 seconds: the intake makes all its Lifecare calls within it, and an attachment upload onto
  an actualisation has taken about 40.
- A client error does not count against the `lifecare-integrator` circuit breaker, which takes no effect at all, see
  the root README.
- The archive is best effort and never fails the step, see below.
- The person is always the process's `applicant` party id. Lifecare's keys (service, payment and actualisation ids)
  come from care-management's errand or from what the step found for that errand. The one exception is the record
  step, which takes the actualisation, its service and the caseworker from the variables the create step wrote
  ([adr/0017](../adr/0017-actualisation-in-two-steps.md)).

### Payment status

`PaymentStatusService` reads whether the payments Draken registered for the errand have gone out. Draken links each
payment it registers to the errand, so the step checks only the linked ones
([adr/0018](../adr/0018-payment-status-reads-linked-payments.md)):

1. Read the errand from care-management: its `lifecarePaymentIds`.
2. The deadline is three working days (`WorkingDayCalendar`) after the decision day. Each `PAYMENT` decision on the
   errand gives a day, its `decisionDate` or, without one, the Swedish date of its `created`. The decision day is the
   earliest of these, and today when there is none. `paymentOverdue` is true from the day after the deadline, while
   unpaid ([adr/0011](../adr/0011-payment-deadline-computed-here.md)).
3. No linked payment: not paid, and nothing is read from Lifecare.
4. Otherwise read the applicant's payments from the first day of the month before the application month up to the
   last day of the application month, or up to today's date one month on when that is later. The window runs ahead of
   today because a payment registered for a coming pay day is dated ahead. The errand is paid when every linked id has
   a pay date among them.

`paymentStatusDetail` is one of the texts in `PaymentStatusService`, with counts only, and empty once paid:

|        Case        |                                Detail                                 |
|--------------------|-----------------------------------------------------------------------|
| No linked payment  | `Ingen utbetalning är kopplad till ärendet ännu`                      |
| Some linked unpaid | `<n> av <m> kopplade utbetalningar är inte utbetalda i Lifecare ännu` |

### Actualisation

`ActualisationService` reproduces what care-management's `actualisation` did, in two steps
([adr/0017](../adr/0017-actualisation-in-two-steps.md)). The create step (`CreateActualisationTask`):

1. An `ACTUALISATION` decision on the errand whose value is an id: that id is the answer, `actualisationCreated` is
   false, and nothing is called in Lifecare. The model then skips the record step.
2. Read the errand. The intake date is the Swedish day of its `created`, else the first of the application month. A
   `data.applicationType` of `NEW` is a new application.
3. Create the actualisation with `POST …/actualisations/intake`
   ([adr/0020](../adr/0020-actualisation-through-the-intake.md)): the applicant, the intake date, the catalogue names
   from `lifecare.actualisation` (`newApplicationType` for a new application, else `type`) and, for anything but a new
   application, `linkExistingCases`. The integrator looks the names up in Lifecare's catalogue, links an existing
   service or investigation when asked, and sets the caseworker of the applicant's open service when it finds one. A
   name the catalogue lacks is a 422: nothing is created and the step raises an incident naming the four names sent.
4. The step completes with `actualisationId`, `actualisationCreated` true, `lifecareServiceId` (the service the
   actualisation is linked to, or none) and `caseworkerUserId` (the caseworker's network id, or the Lifecare user id
   when the network id is blank, or none). A failed create counts as not done and is retried like any failure, so a
   create that timed out in Lifecare but went through leaves a second actualisation.

The record step (`RecordActualisationTask`):

1. `PUT …/actualisation` to care-management with the id, service and caseworker from the create step. care-management
   records them in one transaction and changes nothing on a repeat. A 409 raises an incident: the errand holds
   another actualisation, or another errand holds this one.
2. Archive, best effort: the errand's first `CASE_DATA` attachment as `<errandNumber>_ansokan.pdf` ("Ansökan
   ekonomiskt bistånd <errandNumber>") and its `GENERATED` `sammanstallning.pdf` as `<errandNumber>_bilagor.pdf`
   ("Bilagor till ansökan <errandNumber>"), document and sender type `1`, sender `Draken`, each sent with the
   applicant's party id. A failure does not fail the step, since Lifecare has no idempotent upload and a retry would
   upload the documents again. The outcome goes to care-management as an `ARCHIVE` activity in the step's report: INFO
   when archived or when there was nothing to archive, WARN with the exception type when it failed.

