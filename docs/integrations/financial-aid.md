# Financial aid

api-service-financial-aid. Reads a person's SSBTEK data: what Försäkringskassan, Pensionsmyndigheten, the a-kassor,
CSN and Arbetsförmedlingen have paid out or decided. This service reads it to prepare the income basis of a renewal.

## Used by

|           Worker           |          Topic           |                                         What it does                                          |    Writes     |
|----------------------------|--------------------------|-----------------------------------------------------------------------------------------------|---------------|
| `PrepareIncomeBasisWorker` | `PrepareIncomeBasisTask` | Reads the household's SSBTEK data, runs the income rules, posts the result to care-management | `ssbtekError` |

The step runs in the renewal process, [processes/rakel-ekonomiskt-bistand.md](../processes/rakel-ekonomiskt-bistand.md).

The worker goes through `IncomeBasisService`, which reads through `FinancialAidIntegration` and classifies with the
rules in `service/incomerules`. Those evaluate two DMN decisions in tenant `DRAKEL`, see
[dmn/rakel-ekonomiskt-bistand-decision.md](../dmn/rakel-ekonomiskt-bistand-decision.md) and
[dmn/rakel-eb-svarskvalitet.md](../dmn/rakel-eb-svarskvalitet.md).

## Calls

|                                        Call                                        |                             Purpose                              |
|------------------------------------------------------------------------------------|------------------------------------------------------------------|
| `GET /{municipalityId}/financial-aid?personalNumber={pnr}&fromDate={d}&toDate={d}` | One person's SSBTEK answer over the period, one entry per agency |

## Authentication

OAuth2 client credentials, registration `financial-aid`.

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/financialaid/FinancialAidClient.java`. The answer is an
  untyped map, one entry per agency in the agency's own shape, read by
  `src/main/java/se/sundsvall/drakel/service/incomerules/SsbtekIncomeExtractor.java`.
- Configuration: `integration.financial-aid`, the `financial-aid` OAuth2 registration and circuit breaker in
  `application.yaml`. What each key means is in the root README.

## Behaviour worth knowing

A run of `PrepareIncomeBasisTask`:

1. Reads `municipalityId`, `namespace`, `errandId`, `applicant`, `applicationMonth`, `fromDate` and `toDate`, and
   `coApplicant` when the step maps it. A missing variable, or an `applicationMonth` that is not a year and month
   such as `2026-06`, raises an incident at once.
2. Reads the household's personal numbers from care-management. An applicant without one raises an incident at once:
   the fault is on the errand, so no retry fixes it, and it is not reported as a read failure. An answer without
   content is retried.
3. Reads SSBTEK for the applicant, the co-applicant and every child care-management names with a personal number.
   No co-applicant means no second read.
4. Reports a read failure when an agency answered with an error, or when a read throws on the last attempt. An earlier
   attempt that throws is retried. A read failure posts `ssbtekError: true` with blank classified incomes, not an
   empty list, since care-management reads an empty list as "no incomes this month" and would clear last run's rows.
5. Otherwise classifies the incomes and the a-kassors' answers with the DMN decisions, and posts
   `ssbtekError: false` with the classified incomes, the unhandled items, the change warnings and the applicant's
   day-check facts. An a-kassa answer that could not be verified, and a child without a personal number, become
   unhandled items for the caseworker. The change warnings carry only the studiehjälp September rule of step 6:
   care-management compares the incomes with the previous normberäkning itself.
6. In October it also reads a wider window, from June, for the applicant and every child, for the studiehjälp
   September rule. A failure there is logged and the warning is left out; the next daily run tries again.

Only `ssbtekError` becomes a process variable. The SSBTEK data and the classification leave as the body of the call
to care-management.

The step takes the 15-minute lock, as the other writing steps do. A client error (4xx) from financial-aid, or an
answer without content, counts as a read that throws in step 4: it is retried, and on the last attempt it becomes a
read failure, not an incident.

TODO: the two decisions are published without a tenant today, so every evaluation in `DRAKEL` fails and the step
raises an incident until they are published there, see [todo/deploy.md](../todo/deploy.md).
