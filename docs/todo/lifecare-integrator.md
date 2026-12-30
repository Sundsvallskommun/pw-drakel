# To do: lifecare-integrator

## The integrator's Lifecare timeouts fit within 150 seconds

The intake makes five Lifecare calls in a row (party, proposal, services, users, create) within this service's one
`readTimeout: 150` for lifecare-integrator. If the integrator takes longer and creates the actualisation after this
service gave up, the retry creates a second one. The integrator's timeouts towards Lifecare, and the gateway's if the
call passes it, are set in deployment configuration that this repository does not see.

Done when `readTimeout` is above the integrator's slowest intake, gateway included.
