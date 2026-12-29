# To do: lifecare-integrator

## Take the contract from the integrator's main branch

`src/main/resources/integrations/lifecare-integrator.yaml` is a copy of the integrator's branch
`feature/ownership-checks` at `c7ab82a`, which is not merged. Replace it with the copy on `origin/main` once the
intake and the attachment's `partyId` are merged there.

Done when the copy matches the integrator's `origin/main`.

## The integrator's Lifecare timeouts fit within 150 seconds

The intake makes five Lifecare calls in a row (party, proposal, services, users, create) within this service's one
`readTimeout: 150` for lifecare-integrator. If the integrator takes longer and creates the actualisation after this
service gave up, the retry creates a second one. The integrator's timeouts towards Lifecare, and the gateway's if the
call passes it, are set in deployment configuration that this repository does not see.

Done when the integrator's slowest intake, gateway included, is known to finish within 150 seconds in each environment,
or `readTimeout` is raised above it.
