# rakel-ekonomiskt-bistand-nyansokan

The new application (nyansökan) for financial assistance. Model:
`src/main/resources/processmodels/rakel-ekonomiskt-bistand-nyansokan.bpmn`, deployed under tenant `DRAKEL`, see
[operaton/deployment.md](../operaton/deployment.md).

It has no income preparation: after the actualisation it waits for the decision. From the decision on, the steps,
ids and expressions are those of [rakel-ekonomiskt-bistand-ateransokan.md](rakel-ekonomiskt-bistand-ateransokan.md).

## Started by

As the renewal, see [rakel-ekonomiskt-bistand-ateransokan.md](rakel-ekonomiskt-bistand-ateransokan.md#started-by), on an event with
`processKey` `rakel-ekonomiskt-bistand-nyansokan`. Start variables are those of the renewal, but only `applicant` and `applicationMonth` are required;
`coApplicant`, `fromDate` and `toDate` are not read.

## Phases and steps

1. `set_status_under_beredning`: status `UNDER_REVIEW`.
2. `create_actualisation`, `gateway_actualisation_created` and `record_actualisation`, as in
   [rakel-ekonomiskt-bistand-ateransokan.md](rakel-ekonomiskt-bistand-ateransokan.md#phases-and-steps), then step 3.
3. `set_status_vantar_beslut`: status `AWAITING_DECISION`, which care-management's finalize requires.
4. `handlaggare_decision` waits for the message `PaymentDecisionReceived`.
5. From the decision on: steps 5 to 8 of [rakel-ekonomiskt-bistand-ateransokan.md](rakel-ekonomiskt-bistand-ateransokan.md#phases-and-steps),
   and the withdrawal subprocess the same.

## Workers

As in [rakel-ekonomiskt-bistand-ateransokan.md](rakel-ekonomiskt-bistand-ateransokan.md#workers), without `PrepareIncomeBasisTask`.
`UpdateErrandTask` runs the renewal's six status steps and `set_status_vantar_beslut`.

## Messages and variables

As in [rakel-ekonomiskt-bistand-ateransokan.md](rakel-ekonomiskt-bistand-ateransokan.md#messages-and-variables), without `ssbtekError`.
`PaymentDecisionReceived` is caught directly, not behind an event-based gateway.

## When a step fails

As in [rakel-ekonomiskt-bistand-ateransokan.md](rakel-ekonomiskt-bistand-ateransokan.md#when-a-step-fails). There is no income step, so
every failing step ends in an incident, after its retries or at once by the rules in
[architecture.md](../architecture.md#rules-for-every-step).
