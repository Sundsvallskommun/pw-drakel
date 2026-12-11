# rakel-ekonomiskt-bistand-ateransokan

The renewal application (återansökan) for financial assistance. Model:
`src/main/resources/processmodels/rakel-ekonomiskt-bistand-ateransokan.bpmn`, deployed under tenant `DRAKEL`, see
[operaton/deployment.md](../operaton/deployment.md).

## Started by

This service, in tenant `DRAKEL`, on an errand event from api-service-caremanagement that carries `processKey`
`rakel-ekonomiskt-bistand-ateransokan` and `startAllowed`, when the errand has no running instance of the process. Which events
start a process is in [operaton/process-instances.md](../operaton/process-instances.md#errand-events). The business
key is the errand id. Whether care-management in Drakel sends these events yet is in
[architecture.md](../architecture.md).

Start variables, all strings: `municipalityId`, `namespace`, `applicant` (party id), `coApplicant` (party id,
optional), `applicationMonth` (`yyyy-MM`), `fromDate` and `toDate` (`yyyy-MM-dd`, the SSBTEK window). care-management works the
window out: from the first day of the month two months before the application month to the last day of the
application month, such as `2026-10-01` to `2026-12-31` for `2026-12`. This service takes the dates as sent. No
personal numbers are start variables.

## Phases and steps

1. `set_status_under_beredning`: status `UNDER_REVIEW`.
2. `create_actualisation`: creates the actualisation in Lifecare, unless the errand already has one recorded.
   `gateway_actualisation_created`: `actualisationCreated == true` goes to `record_actualisation`, which records it on
   the errand in care-management and archives the application onto it; otherwise straight to step 3.
3. `bered_inkomstunderlag`: prepares the income basis from SSBTEK and posts it to care-management's calculation
   prepare.
4. `wait_loop`, an event-based gateway, waits for whichever comes first:
   - `daily_retry`, a timer: 30 minutes when `ssbtekError` is `true`, otherwise one day. Then back to step 3.
   - `handlaggare_decision`, the message `PaymentDecisionReceived`. Then step 5.
5. `gateway_beslut`: `paymentDecision == "APPROVED"` goes to step 6; any other value is a rejection:
   `set_status_avslagen` (status `REJECTED`), `close_errand_avslag` (status `CLOSED`), end.
6. `set_status_beviljad`: status `GRANTED`.
7. `check_payment_status`: reads whether the payments linked to the errand have gone out in Lifecare.
8. `gateway_effektuerad`:
   - `paymentEffectuated` is `true`: `set_status_utbetald` (status `PAID`), `close_errand` (status `CLOSED`), end.
   - not effectuated, `paymentOverdue` is `true` and `paymentEscalated` not yet `true`: `notify_payment_overdue`
     notifies the caseworker and sets `paymentEscalated`, so it runs once per instance, then the wait below. The
     notification has subtype `ERRAND`, description `Utbetalning dröjer: beviljat ärende väntar fortfarande` and as
     content `paymentStatusDetail` followed by `. Kontrollera beslut och utbetalning i Lifecare; en utbetalning som
     väntar på registrering körs om från fliken Utbetalning. Ärendet stängs när utbetalningen hittas i Lifecare.`
   - otherwise `wait_payment`, a timer: 5 minutes, one hour once `paymentEscalated` is set. Then back to step 7.

The process never makes a payment, and never closes an errand on a deadline.

No step sets status `AWAITING_DECISION`, which care-management's finalize requires (it also accepts
`SUPPLEMENT_REQUESTED`). care-management's calculation prepare sets it: on each run of `bered_inkomstunderlag` it
moves the errand between `SUPPLEMENT_REQUESTED` and `AWAITING_DECISION` by whether the information is complete,
according to its contract in `src/main/resources/integrations/care-management.yaml`.

At any point, the message `ErrandWithdrawn` starts the interrupting event subprocess `subprocess_aterkallad`, which
ends the instance. care-management sets status `WITHDRAWN` itself; the process writes nothing on the way out.

## Workers

|             Topic              |              Class               |                  Integrations                  |                                                                           Steps                                                                           |
|--------------------------------|----------------------------------|------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------|
| `UpdateErrandTask`             | `UpdateErrandWorker`             | care-management                                | the status steps `set_status_under_beredning`, `set_status_avslagen`, `close_errand_avslag`, `set_status_beviljad`, `set_status_utbetald`, `close_errand` |
| `CreateActualisationTask`      | `CreateActualisationWorker`      | care-management, lifecare-integrator           | `create_actualisation`                                                                                                                                    |
| `RecordActualisationTask`      | `RecordActualisationWorker`      | care-management, lifecare-integrator           | `record_actualisation`                                                                                                                                    |
| `PrepareIncomeBasisTask`       | `PrepareIncomeBasisWorker`       | care-management, financial-aid, Operaton (DMN) | `bered_inkomstunderlag`                                                                                                                                   |
| `CheckPaymentStatusTask`       | `CheckPaymentStatusWorker`       | care-management, lifecare-integrator           | `check_payment_status`                                                                                                                                    |
| `CreateErrandNotificationTask` | `CreateErrandNotificationWorker` | care-management                                | `notify_payment_overdue`                                                                                                                                  |

The workers are under `src/main/java/se/sundsvall/drakel/businesslogic/worker/`. What each sends and reads is in
[integrations/care-management.md](../integrations/care-management.md),
[integrations/financial-aid.md](../integrations/financial-aid.md) and
[integrations/lifecare-integrator.md](../integrations/lifecare-integrator.md).

## Messages and variables

|          Message          |               Caught at                |                                  Correlation                                  |      Brings       |
|---------------------------|----------------------------------------|-------------------------------------------------------------------------------|-------------------|
| `PaymentDecisionReceived` | `handlaggare_decision`, in `wait_loop` | each running instance of the errand, from care-management's `DECISION` event  | `paymentDecision` |
| `ErrandWithdrawn`         | `start_aterkallad`, event subprocess   | each running instance of the errand, from care-management's `WITHDRAWN` event | nothing           |

The errand's instances are found by business key; the message goes to each by its instance id, see
[operaton/process-instances.md](../operaton/process-instances.md#errand-events).

Every step passes `municipalityId`, `namespace` and the business key as `errandId`, except `check_payment_status`,
whose worker takes the business key. Variables written during the run:

|                           Variable                            |                   Written by                   |                                     Read by                                     |
|---------------------------------------------------------------|------------------------------------------------|---------------------------------------------------------------------------------|
| `ssbtekError`                                                 | `PrepareIncomeBasisTask`                       | `daily_retry`                                                                   |
| `paymentEffectuated`, `paymentOverdue`, `paymentStatusDetail` | `CheckPaymentStatusTask`                       | `gateway_effektuerad`; `paymentStatusDetail` becomes the notification's content |
| `paymentEscalated`                                            | the output mapping of `notify_payment_overdue` | `gateway_effektuerad`, `wait_payment`                                           |
| `actualisationCreated`                                        | `CreateActualisationTask`                      | `gateway_actualisation_created`                                                 |
| `actualisationId`, `lifecareServiceId`, `caseworkerUserId`    | `CreateActualisationTask`                      | `RecordActualisationTask`                                                       |

## When a step fails

No step can be skipped: the model catches no error. A failing worker is retried and then raises an incident, which
stops the instance at that step, see [operaton/external-tasks.md](../operaton/external-tasks.md#when-a-worker-fails)
and the rules in [architecture.md](../architecture.md#rules-for-every-step).
An SSBTEK read that fails on the last attempt for any reason but a client error does not raise one: `PrepareIncomeBasisTask` reports it as
`ssbtekError`, and `daily_retry` tries again after 30 minutes.
