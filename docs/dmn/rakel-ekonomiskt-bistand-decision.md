# rakel-ekonomiskt-bistand-decision

Deployment name `rakel-ekonomiskt-bistand-decision`. Tenant: `DRAKEL`. TODO: the decisions are published without a tenant today. Confirm the modeler can publish under one.

The income classification, the income change threshold, the expense rules, the housing cost change and the default
caseworker. Rules for every decision are in [architecture.md](../architecture.md#dmn-decisions).

Paths below are in api-service-caremanagement (careM) under
`src/main/java/se/sundsvall/caremanagement/types/financialassistance/service/`, and in api-service-operaton under
`operaton-workers-financialaid/src/main/java/se/sundsvall/operaton/workers/financialaid/rules/`.

## Decision_inkomstRalista

### Called by

`IncomeRulesEvaluator.classify` in api-service-operaton, from the `prepare-income-basis` worker. Once per SSBTEK income
to carry over, for the applicant, the co-applicant and every child, on each run of the step.

### Inputs

|     Name     |    Type    |                                                    Values                                                     |
|--------------|------------|---------------------------------------------------------------------------------------------------------------|
| `forman`     | string     | Never null. See the benefit names below                                                                       |
| `delforman`  | string     | Never null. SSBTEK's sub-benefit, `""` for a-kassa or when the payment has no single detail row. Open set     |
| `beloppstyp` | string     | Never null. SSBTEK's amount type, `""` for a-kassa or when the payment has no single detail row. Open set     |
| `belopp`     | number     | The net amount. Never null today                                                                              |

`forman` takes these values:

- Försäkringskassan: `formansfamilj.beskrivning` as SSBTEK sends it, trimmed. Open set.
- Pensionsmyndigheten: `PM`, `PM-Prel`.
- A-kassa: `Arbetslöshetsersättning`.
- CSN: `Studiemedel`, `Studiehjalp` (without ä), `Studiestartsstöd`, `Omställningsstudiestöd`.

### Outputs

|      Name       |  Type   |                                                Meaning                                                 |
|-----------------|---------|--------------------------------------------------------------------------------------------------------|
| `atgard`        | string  | `EJ_PA_LISTAN` marks the income as unhandled. Every other value is passed on to careM as it is         |
| `normberakning` | string  | Passed on to careM as it is                                                                            |
| `varning`       | boolean | `true` marks the income as unhandled                                                                   |
| `regel`         | string  | Passed on to careM as it is                                                                            |

### Rows

First row only.

### When it fails

- Decision missing or evaluation error: the step fails, is retried 5 times and becomes an incident.
- Empty result: the income goes to careM with no `atgard` and is neither unhandled nor flagged. A catch-all row that
  answers `EJ_PA_LISTAN` prevents it.

## Decision_inkomstTroskel

### Called by

Two callers, with different failure handling:

1. `IncomeRulesEvaluator.thresholdFor` in api-service-operaton, from `prepare-income-basis`. Once per benefit that has
   an income in the control period, counted across the household.
2. `IncomeChangeFeeder.threshold` in careM, on every daily prepare. Once per Lifecare income type that is new or has
   changed amount since the previous normberäkning. Not called when there is no previous normberäkning.

### Inputs

|   Name   |  Type  |                                                                         Values                                                                          |
|----------|--------|---------------------------------------------------------------------------------------------------------------------------------------------------------|
| `forman` | string | The same benefit names as in `Decision_inkomstRalista`. careM sends the first in sorted order of the names that fed the income type, without trimming |

### Outputs

|       Name       |  Type   |                                                                    Meaning                                                                    |
|------------------|---------|-----------------------------------------------------------------------------------------------------------------------------------------------|
| `troskelProcent` | integer | `< 0` (`-1`): do not compare, and careM does not report a new income either. `0`: warn on any difference. `> 0`: warn above this percentage |
| `regel`          | string  | Appended to the warning text                                                                                                                  |

Both callers default to 12 when `troskelProcent` is missing. Any other output, such as `riktning`, is not read. The
callers compare the absolute change in either direction.

### Rows

First row only.

### When it fails

- Decision missing or evaluation error: in api-service-operaton the step fails, is retried 5 times and becomes an
  incident. careM logs a warning and compares with 12 %.
- Empty result: both compare with 12 % and no rule text.
- `troskelProcent` that is not a number: api-service-operaton fails the step as above. careM compares with 12 %.

## Expense decisions

`Decision_hyra`, `Decision_hemforsakring`, `Decision_hushallsel`, `Decision_akasseavgift`, `Decision_fackavgift`,
`Decision_resor`, `Decision_sjukresor`, `Decision_halsosjukvard`, `Decision_medicin`, `Decision_ovrigtBistand`.

### Called by

`ExpenseRulesService.verdict` in careM, once per cost in the application, on the daily prepare. Stops once the errand
has a calculation saved in Lifecare. The key is chosen by the cost type:

|          Cost type          |            Key             |
|-----------------------------|----------------------------|
| `RENT`                      | `Decision_hyra`            |
| `HOME_INSURANCE`            | `Decision_hemforsakring`   |
| `ELECTRICITY`               | `Decision_hushallsel`      |
| `UNEMPLOYMENT_FUND`         | `Decision_akasseavgift`    |
| `UNION_FEE`                 | `Decision_fackavgift`      |
| `TRAVEL_APPROVED`           | `Decision_resor`           |
| `TRAVEL_MEDICAL_TRANSPORT`  | `Decision_sjukresor`       |
| `MEDICAL_CARE`              | `Decision_halsosjukvard`   |
| `MEDICINE`                  | `Decision_medicin`         |
| `OTHER`                     | `Decision_ovrigtBistand`   |

### Inputs

Every decision gets all five, whether its table uses them or not. They are also available to required decisions such
as the caps in `Decision_hyresGransvarde` and `Decision_hemforsakringTak`.

|       Name        |  Type   |                                       Values                                        |
|-------------------|---------|-------------------------------------------------------------------------------------|
| `ansoktBelopp`    | number  | The applied amount. `0` when missing                                                |
| `godkandForra`    | number  | The amount approved for the cost type last time, from Lifecare. `-1` when unknown   |
| `sokandeAlder`    | integer | The applicant's age. `0` when unknown                                               |
| `antalBarn`       | integer | Number of children in the application. Can be `0`                                   |
| `antalIHushallet` | integer | Number of people in the home. `1` when unknown, but can be `0`                      |

### Outputs

|       Name       |  Type   |                                                    Meaning                                                    |
|------------------|---------|---------------------------------------------------------------------------------------------------------------|
| `approvedAmount` | number  | The amount the process proposes. Missing means the applied amount                                            |
| `bucket`         | string  | `EXPENSE` or `SPECIAL_EXPENSE`. Missing means the cost type's own bucket. Anything else counts as `EXPENSE` |
| `varning`        | boolean | `true` flags the cost for manual review                                                                       |
| `regel`          | string  | The warning text. Blank gives "Utgiften kräver en manuell skälighetsbedömning"                                |

### Rows

First row only.

### When it fails

- Decision missing, evaluation error or `approvedAmount` that is not a number: careM logs a warning and keeps the
  applied amount, flagged for review with the text "Regelverket kunde inte nås".
- Empty result: the applied amount, flagged for review with the text "Regelverket gav inget utslag".
- An evaluation error also counts against careM's `operaton` circuit breaker, which every other careM call to the
  engine shares.

## Decision_ateransokanDelta

### Called by

`RenewalDeltaService.classify` in careM, from the daily prepare. Only while the calculation is not saved in Lifecare,
and only when the previous normberäkning had a household and a housing cost.

### Inputs

|      Name       |  Type   |                                       Values                                        |
|-----------------|---------|-------------------------------------------------------------------------------------|
| `changeKind`    | string  | Always `HOUSING_COST`                                                               |
| `changeCount`   | integer | Always `0`                                                                          |
| `changePercent` | number  | Rent change against the previous housing cost, in percent, signed, no decimals      |

### Outputs

|   Name    |  Type   |                     Meaning                      |
|-----------|---------|--------------------------------------------------|
| `varning` | boolean | `true` gives a `HOUSING_COST_CHANGE` warning     |
| `regel`   | string  | Added to careM's own warning text                |

### Rows

First row only.

### When it fails

Decision missing, evaluation error or empty result: no warning. careM logs a warning on an error.

## Decision_defaultAssignee

### Called by

`DefaultAssigneeService.resolve` in careM, when a financial assistance errand is created without a caseworker. May
run more than once per errand when careM retries the creation.

### Inputs

|       Name       |  Type  |          Values           |
|------------------|--------|---------------------------|
| `municipalityId` | string | The errand's municipality |

### Outputs

|       Name       |  Type  |                                Meaning                                |
|------------------|--------|-----------------------------------------------------------------------|
| `assignedUserId` | string | The user id the errand is assigned to. Blank leaves it unassigned     |

### Rows

First row only.

### When it fails

Decision missing, evaluation error or empty result: the errand is left unassigned. careM logs a warning on an error.
