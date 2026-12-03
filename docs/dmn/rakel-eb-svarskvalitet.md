# rakel-eb-svarskvalitet

Deployment name `rakel-eb-svarskvalitet`. Tenant: `DRAKEL` is the target; today the decisions are published without a tenant. Until they are published under
`DRAKEL`, `PrepareIncomeBasisTask` cannot evaluate `Decision_ssbtekSvarKvalitet` and counts every a-kassa answer as
unverifiable, see [todo/deploy.md](../todo/deploy.md). TODO: confirm the
modeler can publish under a tenant.

How far an organisation's answer in SSBTEK can be trusted. Rules for every decision are in
[architecture.md](../architecture.md#dmn-decisions).

## Decision_ssbtekSvarKvalitet

### Called by

`IncomeRulesEvaluator.classifyAnswer` in this service, under `src/main/java/se/sundsvall/drakel/service/incomerules/`,
from `PrepareIncomeBasisTask`, in tenant `DRAKEL`. Once per answering organisation for the applicant, the co-applicant and every child.
Today the only answers are from the a-kassor.

### Inputs

|           Name           |  Type   |                                        Values                                         |
|--------------------------|---------|---------------------------------------------------------------------------------------|
| `status`                 | string  | `StatusSvarandeOrganisation` as SSBTEK sends it, trimmed. `""` when missing. Open set |
| `ansokningsuppgiftFinns` | boolean | The answer has `AnsoktOmErsattning`                                                   |
| `utbetalningarFinns`     | boolean | The answer has at least one payment                                                   |

### Outputs

|    Name    |  Type  |                                                                                  Meaning                                                                                  |
|------------|--------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `kvalitet` | string | `EJ_KONTROLLERBAR` makes the answer an unhandled line for the caseworker. Any other value, a misspelling included, counts as verified. Blank counts as `EJ_KONTROLLERBAR` |
| `regel`    | string | Added to the unhandled line                                                                                                                                               |

The values the callers name are `SVARAT`, `INGET_HOS_OSS` and `EJ_KONTROLLERBAR`. Only `EJ_KONTROLLERBAR` changes
what happens.

### Rows

First row only.

### When it fails

- Decision missing in tenant `DRAKEL`, or any evaluation error: the service logs a warning and treats the
  answer as `EJ_KONTROLLERBAR` with the text "Regelverket för svarskvalitet kunde inte utvärderas". The step goes on.
- Empty result: `EJ_KONTROLLERBAR` without a rule text.

