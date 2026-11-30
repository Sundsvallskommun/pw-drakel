# To do: deployment

## Publish the income decisions under tenant DRAKEL

`PrepareIncomeBasisTask` evaluates `Decision_inkomstRalista`, `Decision_inkomstTroskel` and
`Decision_ssbtekSvarKvalitet` in tenant `DRAKEL`. They are published without a tenant today, so every run of the step
that has an income to classify raises an incident ("Decision '…' is not published in tenant DRAKEL"). Only answer
quality degrades instead, see [dmn/rakel-eb-svarskvalitet.md](dmn/rakel-eb-svarskvalitet.md).

Publish the deployments `rakel-ekonomiskt-bistand-decision` and `rakel-eb-svarskvalitet` under `DRAKEL`, then delete
their copies without a tenant: careM evaluates the other keys in those deployments without a tenant, which works only
while each key exists in one tenant. Whether the modeler can publish under a tenant is still open, see
[adr/0002](adr/0002-tenant-drakel.md).

Done when `PrepareIncomeBasisTask` runs without an incident in Drakel.
