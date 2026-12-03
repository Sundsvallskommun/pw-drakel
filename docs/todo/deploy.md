# To do: deployment

## Remove the process definitions without a tenant before the first deployment

The Drakel engine holds `rakel-ekonomiskt-bistand`, `rakel-ekonomiskt-bistand-nyansokan` and
`rakel-ekonomiskt-bistand-tillaggsansokan` deployed without a tenant, with api-service-operaton's topics. This service
deploys the same keys under `DRAKEL` at startup. care-management starts the processes by key without a tenant, which
fails once a key exists in two tenants.

Delete the definitions without a tenant from the Drakel engine before this service first starts there. The engine refuses
to delete a definition with running instances unless the delete cascades, which deletes the instances too, so
finish or cancel them first.

Done when each of the three keys exists in tenant `DRAKEL` only.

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
