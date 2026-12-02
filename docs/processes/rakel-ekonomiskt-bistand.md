# rakel-ekonomiskt-bistand

The renewal application (återansökan) for financial assistance. Model:
`src/main/resources/processmodels/rakel-ekonomiskt-bistand.bpmn`, deployed under tenant `DRAKEL`, see
[operaton/deployment.md](../operaton/deployment.md).

## Started by

This service, in tenant `DRAKEL`, on api-service-caremanagement's `CREATE` event for a renewal errand, see
[operaton/process-instances.md](../operaton/process-instances.md#errand-events). Until care-management sends these
events, it starts the process itself, by key without a tenant. The business key is the errand id.

Start variables, all strings: `municipalityId`, `namespace`, `applicant` (party id), `coApplicant` (party id,
optional), `applicationMonth` (`yyyy-MM`), `fromDate` and `toDate` (the SSBTEK window, two months before the
application month to its end). No personal numbers are start variables.

## Phases and steps

1. `set_status_under_beredning`: status `UNDER_REVIEW`.
2. `create_actualisation`: creates the actualisation in Lifecare.
3. `bered_inkomstunderlag`: prepares the income basis from SSBTEK and posts it to care-management's calculation
   prepare.
4. `wait_loop`, an event-based gateway, waits for whichever comes first:
   - `daily_retry`, a timer: 30 minutes when `ssbtekError` is `true`, otherwise one day. Then back to step 3.
   - `handlaggare_decision`, the message `PaymentDecisionReceived`. Then step 5.
5. `gateway_beslut`: `paymentDecision == "APPROVED"` goes to step 6; any other value is a rejection:
   `set_status_avslagen` (status `REJECTED`), `close_errand_avslag` (status `CLOSED`), end.
6. `set_status_beviljad`: status `GRANTED`.
7. `check_payment_status`: reads whether the decision's payments have gone out in Lifecare.
8. `gateway_effektuerad`:
   - `paymentEffectuated` is `true`: `set_status_utbetald` (status `PAID`), `close_errand` (status `CLOSED`), end.
   - not effectuated, `paymentOverdue` is `true` and the caseworker not yet notified: `notify_payment_overdue`
     notifies the caseworker once and sets `paymentEscalated`, then the wait below.
   - otherwise `wait_payment`, a timer: 5 minutes, one hour once `paymentEscalated` is set. Then back to step 7.

The process never makes a payment, and never closes an errand on a deadline.

At any point, the message `ErrandWithdrawn` starts the interrupting event subprocess `subprocess_aterkallad`, which
ends the instance. care-management sets status `WITHDRAWN` itself; the process writes nothing on the way out.

## Workers

|             Topic              |              Class               |                  Integrations                  |          Steps           |
|--------------------------------|----------------------------------|------------------------------------------------|--------------------------|
| `UpdateErrandTask`             | `UpdateErrandWorker`             | care-management                                | the six status steps     |
| `CreateActualisationTask`      | `CreateActualisationWorker`      | care-management, lifecare-integrator           | `create_actualisation`   |
| `PrepareIncomeBasisTask`       | `PrepareIncomeBasisWorker`       | care-management, financial-aid, Operaton (DMN) | `bered_inkomstunderlag`  |
| `CheckPaymentStatusTask`       | `CheckPaymentStatusWorker`       | care-management, lifecare-integrator           | `check_payment_status`   |
| `CreateErrandNotificationTask` | `CreateErrandNotificationWorker` | care-management                                | `notify_payment_overdue` |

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
| `actualisationId`                                             | `CreateActualisationTask`                      | nothing in the model                                                            |

## When a step fails

No step can be skipped: the model catches no error. A failing worker is retried and then raises an incident, which
stops the instance at that step, see [operaton/external-tasks.md](../operaton/external-tasks.md#when-a-worker-fails)
and the rules in [architecture.md](../architecture.md#rules-for-every-step).
An SSBTEK read that fails on the last attempt does not raise one: `PrepareIncomeBasisTask` reports it as
`ssbtekError`, and `daily_retry` tries again after 30 minutes.
