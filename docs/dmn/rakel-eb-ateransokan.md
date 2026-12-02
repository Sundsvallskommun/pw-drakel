# rakel-eb-ateransokan

Deployment name `rakel-eb-ateransokan`. Tenant: `DRAKEL` is the target; today the decisions are published without a tenant. careM evaluates them without
naming a tenant, so they work either way while each key exists in one tenant only. TODO: confirm the modeler can
publish under a tenant.

Warnings from the answers in a renewal application and from comparing it with the previous normberäkning. Rules for
every decision are in [architecture.md](../architecture.md#dmn-decisions).

All three decisions are called by `ApplicationRulesService` in api-service-caremanagement (careM), under
`src/main/java/se/sundsvall/caremanagement/types/financialassistance/service/`, on every daily prepare, and share
one set of outputs and one failure handling, described at the end.

## Decision_ansokanFragor

### Called by

`ApplicationRulesService.question`, once per question below. A question careM has no answer to is not asked.

### Inputs

|  Name   |  Type  |       Values        |
|---------|--------|---------------------|
| `fraga` | string | See the table below |
| `svar`  | string | See the table below |

|         `fraga`          |                                                                                               `svar`                                                                                                |
|--------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `BARN_BOENDE_OMFATTNING` | `FULL_TIME`, `HALF_TIME`, `OTHER`. Once per child                                                                                                                                                   |
| `BARN_BOENDE_ANDRAT`     | `JA`, `NEJ`                                                                                                                                                                                         |
| `BOENDESITUATION_ANDRAD` | `JA`, `NEJ`                                                                                                                                                                                         |
| `INKOMST_TYP`            | `OTHER_INCOME`, `FINANCIAL_AID_OTHER_MUNICIPALITY`, `SALARY`, `SWISH_DEPOSITS`, `OCCUPATIONAL_PENSION_INSURANCE`, `CHILD_SUPPORT`, `RENT_SHARE_FROM_CHILD`. Once per income type in the application |
| `NY_ERSATTNING_SOKT`     | `JA`, `NEJ`                                                                                                                                                                                         |
| `NYA_TILLGANGAR`         | `JA`, `NEJ`                                                                                                                                                                                         |
| `PLANERING`              | `WORK`, `JOBSEEKING`, `SICK_LEAVE`, `SFI`, `OTHER`. Once per planning                                                                                                                               |
| `SAMMA_UTBETALNINGSSATT` | `JA`, `NEJ`. Once per person                                                                                                                                                                        |
| `BILAGOR`                | `JA`, `NEJ`                                                                                                                                                                                         |
| `VISTELSE_SUNDSVALL`     | `JA`, `NEJ`                                                                                                                                                                                         |

### Placeholders careM fills in `regel`

The first occurrence of each is replaced:

- `BARN_BOENDE_OMFATTNING`: `PERSONNUMMER` with the child's name.
- `PLANERING`: `NAMN`, `HELTID 100%/DELTID 75%/50%/25%`, `HELTID/DELTID`, `1/2/3`, `A/B/C/D` and `XX` with the
  planning's details.

Codes for `varningskod`: `CHILD_NOT_FULL_TIME`, `CHILDREN_RESIDENCE_CHANGED`, `HOUSING_SITUATION_CHANGED`,
`SALARY_JOB_STIMULUS`, `PENDING_BENEFIT`, `NEW_ASSETS`, `PLANNING_REVIEW`, `PAYMENT_METHOD_CHANGED`,
`ATTACHMENTS_PRESENT`, `STAY_OUTSIDE_MUNICIPALITY`.

## Decision_inkomstMotForegaende

### Called by

`ApplicationRulesService.incomeAgainstPrevious`, once per income type below. Not called when the type has no amount in
either the application or the previous normberäkning.

### Inputs

|       Name        |  Type   |                                        Values                                        |
|-------------------|---------|--------------------------------------------------------------------------------------|
| `inkomstslag`     | string  | `SALARY`, `OCCUPATIONAL_PENSION_INSURANCE`, `CHILD_SUPPORT`, `RENT_SHARE_FROM_CHILD` |
| `fannsForegaende` | boolean | The previous normberäkning had the type. `false` for all when Lifecare can't be read |
| `finnsIAnsokan`   | boolean | The application has an income of the type                                            |
| `summaForegaende` | number  | The previous amount. Can be `null`                                                   |
| `summaAnsokan`    | number  | The applied amount, summed. Can be `null`                                            |

Codes for `varningskod`: `INCOME_MISSING_VS_PREVIOUS_CALCULATION`, `INCOME_AMOUNT_MISMATCH_PREVIOUS_CALCULATION`.

## Decision_ansokanMotBerakning

### Called by

`ApplicationRulesService.againstPreviousCalculation`, once per comparison below, when the previous normberäkning had
a household. careM decides whether a comparison can be made:

- `BARN_PERSONNUMMER` only when the applicant has children under 21 and every child has a partyId on both sides.
- `ANTAL_I_BOSTADEN` only when the housing has not changed and the application gives a count.
- `NORM` only when both norms are known.

### Inputs

|         Name         |  Type   |                                 Values                                  |
|----------------------|---------|-------------------------------------------------------------------------|
| `jamforelse`         | string  | `BARN_PERSONNUMMER`, `ANTAL_I_BOSTADEN`, `NORM`                         |
| `sammaSomForegaende` | boolean | The children, the number of people or the norm is the same as last time |

### Placeholders careM fills in `regel`

`ANTAL` twice: the count in the application, then the previous count. `NORM` twice: the applied norm, then the
previous norm.

Codes for `varningskod`: `CHILDREN_MISMATCH_PREVIOUS_CALCULATION`, `HOUSEHOLD_COUNT_MISMATCH_PREVIOUS_CALCULATION`,
`NORM_MISMATCH_PREVIOUS_CALCULATION`.

## Outputs, rows and failure handling for all three

### Outputs

|     Name      |  Type   |                                                         Meaning                                                          |
|---------------|---------|--------------------------------------------------------------------------------------------------------------------------|
| `varning`     | boolean | `true` gives a warning. `false` gives none, whatever the other outputs say                                               |
| `varningskod` | string  | The warning's type, used as it is. `-` or blank gives `APPLICATION_REVIEW`. Must be one of the codes listed per decision |
| `regel`       | string  | The warning text, with the placeholders filled. `-` or blank gives "Kontrollera uppgiften i ansökan"                     |

`varningskod` is the warning type careM stores. A code careM does not know is stored without a display name. A code
careM sets elsewhere, such as `EXPENSE_REVIEW`, `HOUSING_COST_CHANGE`, `NEW_INCOME` or `INCOME_CHANGE`, can make the
daily prepare fail. Use only the codes listed under each decision, and add a new code to careM before a table emits it.

### Rows

First row only.

### When it fails

Decision missing, evaluation error or empty result: no warning. careM logs a warning on an error.
