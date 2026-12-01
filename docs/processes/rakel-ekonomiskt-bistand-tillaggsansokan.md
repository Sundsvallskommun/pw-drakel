# rakel-ekonomiskt-bistand-tillaggsansokan

The supplementary application (tilläggsansökan) for financial assistance. Model:
`src/main/resources/processmodels/rakel-ekonomiskt-bistand-tillaggsansokan.bpmn`, deployed under tenant `DRAKEL`, see
[operaton/deployment.md](../operaton/deployment.md).

The model is the new application's, step for step, under its own key. Only who starts it differs.

## Started by

api-service-caremanagement, when a supplementary-application errand is created, by key without a tenant (until this
service starts the processes itself, [adr/0004](../adr/0004-processes-started-through-this-service.md)). The business
key is the errand id. Start variables as in
[rakel-ekonomiskt-bistand-nyansokan.md](rakel-ekonomiskt-bistand-nyansokan.md#started-by).

## Phases and steps

As in [rakel-ekonomiskt-bistand-nyansokan.md](rakel-ekonomiskt-bistand-nyansokan.md#phases-and-steps).

## Workers

As in [rakel-ekonomiskt-bistand-nyansokan.md](rakel-ekonomiskt-bistand-nyansokan.md#workers).

## Messages and variables

As in [rakel-ekonomiskt-bistand-nyansokan.md](rakel-ekonomiskt-bistand-nyansokan.md#messages-and-variables).

## When a step fails

As in [rakel-ekonomiskt-bistand.md](rakel-ekonomiskt-bistand.md#when-a-step-fails).
