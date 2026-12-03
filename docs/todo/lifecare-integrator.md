# To do: lifecare-integrator

## Take the contract from the integrator's main branch

`src/main/resources/integrations/lifecare-integrator.yaml` is a copy of the integrator's branch `refactor`, which is
not pushed. Replace it with the copy on `origin/main` once `refactor` is merged there.

Done when the copy matches the integrator's `origin/main`.

## An OAuth2 client for this service in each environment

The registration `lifecare-integrator` needs a client id and secret that the gateway accepts for the integrator, in
each environment the service runs in.

Done when the service reads from the integrator in every environment.

## The integrator logs each call against the errand

Every call carries `X-Sent-By` and the errand in `X-Reference`. The integrator's access log reads both, but it is not
deployed, so nothing records the process's Lifecare access per errand yet; care-management did while it made the
calls.

Done when the integrator with the access log is deployed in each environment this service runs in.
