# rakel-ekonomiskt-bistand-nyansokan

The new application (nyansökan) for financial assistance. Model:
`src/main/resources/processmodels/rakel-ekonomiskt-bistand-nyansokan.bpmn`, deployed under tenant `DRAKEL`, see
[operaton/deployment.md](../operaton/deployment.md).

It has no income preparation: after the actualisation it waits for the decision. From the decision on, the steps,
ids and expressions are those of [rakel-ekonomiskt-bistand.md](rakel-ekonomiskt-bistand.md).

## Started by

api-service-caremanagement, when a new-application errand is created, by key without a tenant (until this service
starts the processes itself, [adr/0004](../adr/0004-processes-started-through-this-service.md)). The business key is
the errand id. Start variables are those of the renewal; `coApplicant`, `fromDate` and `toDate` are set but not read.

## Phases and steps

1. `set_status_under_beredning`: status `UNDER_REVIEW`.
2. `create_actualisation`: creates the actualisation in Lifecare.
3. `set_status_vantar_beslut`: status `AWAITING_DECISION`, which care-management's finalize requires.
4. `handlaggare_decision` waits for the message `PaymentDecisionReceived`.
5. From the decision on: steps 5 to 8 of [rakel-ekonomiskt-bistand.md](rakel-ekonomiskt-bistand.md#phases-and-steps),
   and the withdrawal subprocess the same.

## Workers

As in [rakel-ekonomiskt-bistand.md](rakel-ekonomiskt-bistand.md#workers), without `PrepareIncomeBasisTask`.
`UpdateErrandTask` runs seven status steps here.

## Messages and variables

As in [rakel-ekonomiskt-bistand.md](rakel-ekonomiskt-bistand.md#messages-and-variables), without `ssbtekError`.
`PaymentDecisionReceived` is caught directly, not behind an event-based gateway.

## When a step fails

As in [rakel-ekonomiskt-bistand.md](rakel-ekonomiskt-bistand.md#when-a-step-fails). Every failing step ends in an
incident after its retries.
