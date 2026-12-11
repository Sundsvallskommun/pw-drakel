# To do: deployment

## Remove the process definitions without a tenant before the first deployment

The Drakel engine holds `rakel-ekonomiskt-bistand-nyansokan` and `rakel-ekonomiskt-bistand-tillaggsansokan` deployed
without a tenant, with api-service-operaton's topics. This service deploys the same keys under `DRAKEL` at startup.
care-management starts the processes by key without a tenant, which fails once a key exists in two tenants. The
renewal's old definition without a tenant, `rakel-ekonomiskt-bistand`, no longer shares a key with this service's
`rakel-ekonomiskt-bistand-ateransokan`.

Delete the definitions without a tenant from the Drakel engine before this service first starts there. The engine refuses
to delete a definition with running instances unless the delete cascades, which deletes the instances too, so
finish or cancel them first.

Done when each of the two keys exists in tenant `DRAKEL` only.

## Publish the income decisions under tenant DRAKEL

`PrepareIncomeBasisTask` evaluates `Decision_inkomstRalista` and `Decision_ssbtekSvarKvalitet` in tenant `DRAKEL`.
They are published without a tenant today, so every run of the step that has an income to classify raises an incident
("Decision '…' is not published in tenant DRAKEL"). The missing `Decision_ssbtekSvarKvalitet` raises none: the step
counts every a-kassa answer as unverifiable and goes on, see
[dmn/rakel-eb-svarskvalitet.md](../dmn/rakel-eb-svarskvalitet.md).

Publish the deployments `rakel-ekonomiskt-bistand-decision` and `rakel-eb-svarskvalitet` under `DRAKEL`, then delete
their copies without a tenant: careM evaluates the other keys in those deployments without a tenant, which works only
while each key exists in one tenant. Whether the modeler can publish under a tenant is still open, see
[adr/0002](../adr/0002-tenant-drakel.md).

Done when `PrepareIncomeBasisTask` runs without an incident in Drakel.

## Rename the renewal process together with care-management

The renewal process is `rakel-ekonomiskt-bistand-ateransokan`, formerly `rakel-ekonomiskt-bistand`. care-management
starts it by the key in `FinancialAssistanceProcessStarter.PROCESS_KEY_RENEWAL`, and this service answers an unknown
key with 422, which care-management does not deliver again. The two services are deployed together.

Test environments hold instances of `rakel-ekonomiskt-bistand` in `DRAKEL`. Events with the new key do not reach them,
see [operaton/deployment.md](../operaton/deployment.md#bpmn-at-startup), and care-management answers 409 to a report
for an errand whose process row has the other key. At the deployment, delete those instances and their errands'
process rows in care-management, then the old definition.

Done when no environment holds `rakel-ekonomiskt-bistand` in `DRAKEL` and care-management starts the renewal by the
new key.

## Set the October rule warning text in the config server

`october-rule.warning` has no default, and the service does not start without it; only the test profiles carry a
provisional text. Verksamheten writes the real one, set per environment in the config server.

Done when every environment has the property set to verksamhetens text.

## Deploy financial-aid's agency status

`SsbtekAvailability` tells an agency that could not answer from one with nothing to report by the `status` in
financial-aid's answer. That `status` is on api-service-financial-aid's branch `agency-status-in-response`, which is not
merged or deployed. Until it is, financial-aid sends no `status`, and an agency that could not answer reads as one with
no incomes, as before.

Done when financial-aid sends `status` in every environment this service runs in.
