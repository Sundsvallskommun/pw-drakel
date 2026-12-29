# To do: lifecare-integrator

## Take the contract from the integrator's main branch

`src/main/resources/integrations/lifecare-integrator.yaml` is a copy of the integrator's branch
`feature/ownership-checks` at `c7ab82a`, which is not merged. Replace it with the copy on `origin/main` once the
intake and the attachment's `partyId` are merged there.

Done when the copy matches the integrator's `origin/main`.

## Release only once the intake is deployed

The create step calls `POST …/actualisations/intake`, which no environment has yet. Released before it, every new
actualisation raises an incident.

Done when the integrator with the intake is deployed in each environment this service runs in.

## Release before the integrator's ownership check

The record step sends the applicant's `partyId` with each archived document, which the integrator's attachment upload
will require. Deployed in an environment before this service, the integrator answers every upload with 400. The
archive only warns, so the application never reaches Lifecare.

Done when this service with `partyId` runs in each environment before the integrator with the ownership check does.

## An OAuth2 client for this service in each environment

The registration `lifecare-integrator` needs a client id and secret that the gateway accepts for the integrator, in
each environment the service runs in.

Done when the service reads from the integrator in every environment.

## The integrator logs each call against the errand

Every call carries `X-Sent-By` and the errand in `X-Reference`. The integrator's access log reads both, but it is not
deployed, so nothing records the process's Lifecare access per errand yet; care-management did while it made the
calls.

Done when the integrator with the access log is deployed in each environment this service runs in.

## The integrator's Lifecare timeouts fit within 150 seconds

The intake makes five Lifecare calls in a row (party, proposal, services, users, create) within this service's one
`readTimeout: 150` for lifecare-integrator. If the integrator takes longer and creates the actualisation after this
service gave up, the retry creates a second one. The integrator's timeouts towards Lifecare, and the gateway's if the
call passes it, are set in deployment configuration that this repository does not see.

Done when the integrator's slowest intake, gateway included, is known to finish within 150 seconds in each environment,
or `readTimeout` is raised above it.
