# rakel-eb-periodkontroll

Deployment name `rakel-eb-periodkontroll`. Tenant: `DRAKEL` is the target; today the decisions are published without a tenant. careM evaluates them without
naming a tenant, so they work either way while each key exists in one tenant only. TODO: confirm the modeler can
publish under a tenant.

The day check of day-benefit payments (aktivitetsstöd, utvecklings- and etableringsersättning). Rules for every
decision are in [architecture.md](../architecture.md#dmn-decisions).

## Decision_dagersattningDagkontroll

### Called by

`PeriodRulesService.dayCheck` in api-service-caremanagement (careM), under
`src/main/java/se/sundsvall/caremanagement/types/financialassistance/service/`, on every daily prepare. The control
month is the month before the application month. Once per day-benefit payment in it, or once with
`utbetalningFinns = false` when there is none.

The day facts (`afEkonomisktBeslut`, `allaDagarForbrukade`) come from this service's `PrepareIncomeBasisTask`, which
reads them from SSBTEK for the applicant and sends them to careM.

### Inputs

`null` is a real value here: the table must handle it for every input marked nullable.

|           Name            |  Type   | Nullable |                                                        Values                                                         |
|---------------------------|---------|----------|-----------------------------------------------------------------------------------------------------------------------|
| `afEkonomisktBeslut`      | boolean | yes      | Arbetsförmedlingen reports an ekonomiskt beslut for the control month. `null` when the facts could not be read        |
| `allaDagarForbrukade`     | boolean | yes      | Försäkringskassan reports all 450 days used, or 450 days or more are used. `null` when unknown                        |
| `utbetalningFinns`        | boolean | no       | `false` for the call that reports a missing payment                                                                   |
| `periodLasbar`            | boolean | yes      | The payment covers exactly one calendar month. `null` when there is no payment                                        |
| `uttagnaDagar`            | number  | yes      | Days paid, may be a half day. `null` when there is no payment                                                         |
| `ickeRodaDagar`           | integer | yes      | Days in the period that are neither a Saturday, a Sunday nor a public holiday. `null` unless `periodLasbar` is `true` |
| `ickeRodaDagarAlternativ` | integer | yes      | An alternative count of the same. Equal to `ickeRodaDagar` today. `null` unless `periodLasbar` is `true`              |

### Outputs

|   Name    |  Type   |                                             Meaning                                              |
|-----------|---------|--------------------------------------------------------------------------------------------------|
| `varning` | boolean | `true` gives an `SSBTEK_DAY_CHECK` warning                                                       |
| `regel`   | string  | The warning text, used as it is. Must be set on every row that warns: careM has no fallback text |

### Rows

First row only.

### When it fails

Decision missing, evaluation error or empty result: no warning. careM logs a warning on an error.
