# rakel-ekonomiskt-bistand-tillaggsansokan

The supplementary application (tilläggsansökan) for financial assistance. Model:
`src/main/resources/processmodels/rakel-ekonomiskt-bistand-tillaggsansokan.bpmn`, deployed under tenant `DRAKEL`, see
[operaton/deployment.md](../operaton/deployment.md).

The model is the new application's, step for step. Two things differ:

- The key, `rakel-ekonomiskt-bistand-tillaggsansokan`, which care-management sends as `processKey` for a
  supplementary-application errand.
- The actualisation type, though not through the model. `create_actualisation` picks it from the errand's
  `data.applicationType`: only `NEW` gets `lifecare.actualisation.newApplicationType`, so a supplementary
  application gets `lifecare.actualisation.type`, as a renewal does, see
  [integrations/lifecare-integrator.md](../integrations/lifecare-integrator.md#actualisation).

## Started by

As the renewal, see [rakel-ekonomiskt-bistand-ateransokan.md](rakel-ekonomiskt-bistand-ateransokan.md#started-by), on an event with
`processKey` `rakel-ekonomiskt-bistand-tillaggsansokan`. Start variables as in
[rakel-ekonomiskt-bistand-nyansokan.md](rakel-ekonomiskt-bistand-nyansokan.md#started-by).

## Phases and steps

As in [rakel-ekonomiskt-bistand-nyansokan.md](rakel-ekonomiskt-bistand-nyansokan.md#phases-and-steps).

## Workers

As in [rakel-ekonomiskt-bistand-nyansokan.md](rakel-ekonomiskt-bistand-nyansokan.md#workers).

## Messages and variables

As in [rakel-ekonomiskt-bistand-nyansokan.md](rakel-ekonomiskt-bistand-nyansokan.md#messages-and-variables).

## When a step fails

As in [rakel-ekonomiskt-bistand-ateransokan.md](rakel-ekonomiskt-bistand-ateransokan.md#when-a-step-fails).
