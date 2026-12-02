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

Every call carries `X-Sent-By` and the errand in `X-Errand-Id`. The integrator reads neither today, so nothing records
the process's Lifecare access per errand; care-management did while it made the calls. The integrator should log each
call with the caller and the errand, and refuse a read it cannot log.

Done when the integrator logs every call from this service with its errand.
