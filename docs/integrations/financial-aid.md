# Financial aid

api-service-financial-aid. Reads a person's SSBTEK data: what Försäkringskassan, Pensionsmyndigheten, the a-kassor,
CSN and Arbetsförmedlingen have paid out or decided. This service reads it to prepare the income basis of a renewal.

## Used by

|           Worker           |          Topic           |                                         What it does                                          |    Writes     |
|----------------------------|--------------------------|-----------------------------------------------------------------------------------------------|---------------|
| `PrepareIncomeBasisWorker` | `PrepareIncomeBasisTask` | Reads the household's SSBTEK data, runs the income rules, posts the result to care-management | `ssbtekError` |

The step runs in the renewal process, [processes/rakel-ekonomiskt-bistand-ateransokan.md](../processes/rakel-ekonomiskt-bistand-ateransokan.md).

The worker goes through `IncomeBasisService`, which reads through `FinancialAidIntegration` and classifies with the
rules in `service/incomerules`. Those evaluate two DMN decisions in tenant `DRAKEL`, see
[dmn/rakel-ekonomiskt-bistand-decision.md](../dmn/rakel-ekonomiskt-bistand-decision.md) and
[dmn/rakel-eb-svarskvalitet.md](../dmn/rakel-eb-svarskvalitet.md).

## Calls

|                                        Call                                        |                             Purpose                              |
|------------------------------------------------------------------------------------|------------------------------------------------------------------|
| `GET /{municipalityId}/financial-aid?personalNumber={pnr}&fromDate={d}&toDate={d}` | One person's SSBTEK answer over the period, one entry per agency |

The answer's agency keys, as `SsbtekIncomeExtractor` reads them:

|  Key  |                              Agency                              |                              Read for                              |
|-------|------------------------------------------------------------------|--------------------------------------------------------------------|
| `fk`  | Försäkringskassan; Pensionsmyndigheten's payments come inside it | Incomes, and the day-check facts on consumed days                  |
| `so`  | The a-kassor, each answering for itself                          | Arbetslöshetsersättning as income, and each a-kassa's answer       |
| `csn` | CSN                                                              | Studiemedel, studiehjälp, studiestartsstöd, omställningsstudiestöd |
| `af`  | Arbetsförmedlingen                                               | The day-check facts on economic decision periods only              |

Each a-kassa's answer under `so` is rated by `Decision_ssbtekSvarKvalitet`. One rated unverifiable, or one the
decision cannot rate, becomes an unhandled item for the caseworker and never reads as "no income", see
[dmn/rakel-eb-svarskvalitet.md](../dmn/rakel-eb-svarskvalitet.md). `so` answering with an error as a whole is a read
failure, see step 4 below.

An agency that gave no data is an empty object. The answer's `status` tells why, with one entry per agency:

|     Field     |                                                   Meaning                                                    |
|---------------|--------------------------------------------------------------------------------------------------------------|
| `result`      | `DATA`, `NO_DATA` (answered with neither data nor an error), `ERROR` or `NOT_ASKED`                          |
| `fromDate`    | First day the agency was asked about. For `af` and `csn` it can be later than the `fromDate` sent            |
| `toDate`      | Last day the agency was asked about                                                                          |
| `errorSource` | `SSBT` when the error is SSBTEK's, `BT` when it is the agency's. Absent unless the agency gave an error code |
| `errorCode`   | The agency's error code. The agency's message is never passed on, since it may hold personal data            |

## Authentication

OAuth2 client credentials, registration `financial-aid`.

## Code and configuration

- Client: `src/main/java/se/sundsvall/drakel/integration/financialaid/FinancialAidClient.java`, written by hand against
  financial-aid's contract in `src/main/resources/integrations/financial-aid.yaml`. The answer, `FinancialAidResponse`,
  is generated from the contract into `generated.se.sundsvall.financialaid`. Each agency's entry in it is an untyped
  map in the agency's own shape, read by
  `src/main/java/se/sundsvall/drakel/service/incomerules/SsbtekIncomeExtractor.java`. `fromDate` and `toDate` go as
  dates (`yyyy-MM-dd`), as the contract requires.
- Configuration: `integration.financial-aid`, the `financial-aid` OAuth2 registration and circuit breaker in
  `application.yaml`. What each key means is in the root README.

## Behaviour worth knowing

A run of `PrepareIncomeBasisTask`:

1. Reads `municipalityId`, `namespace`, `errandId`, `applicant`, `applicationMonth`, `fromDate` and `toDate`, and
   `coApplicant` when the step maps it. A missing variable, an `applicationMonth` that is not a month (`yyyy-MM`)
   such as `2026-06`, or a `fromDate` or `toDate` that is not a date (`yyyy-MM-dd`) such as `2026-04-01`, raises an
   incident at once.
2. Reads the household's personal numbers from care-management. An applicant without one raises an incident at once:
   the fault is on the errand, so no retry fixes it, and it is not reported as a read failure. An answer without
   content is retried.
3. Reads SSBTEK for the applicant, the co-applicant and every child care-management names with a party id and a
   personal number, over `fromDate` to `toDate`. A child without a party id cannot be placed in the calculation and is
   left out. The co-applicant is the one the process names in `coApplicant`:
   - `coApplicant` set and care-management has a personal number for the co-applicant: it is read.
   - `coApplicant` set and care-management has none: nothing is read for the co-applicant, and the unhandled item
     `Medsökandens inkomster kunde inte läsas: personnummer saknas` tells the caseworker.
   - `coApplicant` not set and care-management names a co-applicant anyway: nothing is read and a warning is logged.
     care-management's household answer has no party id for the co-applicant, so this service cannot fill in
     `coApplicant` itself, and the calculation has no column for incomes without one.
4. Reports a read failure when, for any person, `status` gives `ERROR` for one of the agencies the income rules read
   (`fk`, `so`, `csn`) ([todo/ssbtek.md](../todo/ssbtek.md)), or when a read throws on the last attempt. An earlier
   attempt that throws is retried. An answer without `status`, as from a financial-aid that does not send it yet,
   counts as no read failure. The warning logged names each failed agency with its error source and code, such as
   `fk ERROR BT/403`, never the agency's message. A read failure posts `errandId`, `applicationMonth`, `applicant`, `coApplicant`
   when the process names one, `ssbtekError: true`, `classifiedIncomes` as the empty string `""`, and
   `unhandledIncomes` and `changeWarnings` as empty lists. It sends no `dayCheckBasis`. `classifiedIncomes` is a
   string holding a JSON list, and it is blank rather than `"[]"` because care-management reads an empty list as "no
   incomes this month" and would clear last run's rows.
5. Otherwise classifies the incomes and the a-kassors' answers with the DMN decisions, and posts
   `ssbtekError: false` with the classified incomes, the unhandled items, the change warnings and the applicant's
   day-check facts. An a-kassa answer that could not be verified, a co-applicant without a personal number and a child
   without one become unhandled items for the caseworker. The change warnings carry only the studiehjälp September
   rule of step 6: care-management compares the incomes with the previous normberäkning itself
   ([adr/0010](../adr/0010-ssbtek-with-the-process.md)). The comparison period fills in a benefit only for the person
   who has none of it in the control period: the applicant, the co-applicant and each child are kept apart
   ([adr/0015](../adr/0015-comparison-period-per-person-october-read-once.md)).
6. In October the applicant and every child are read once, from June 1 (or `fromDate` when earlier) to the end of
   October or today when earlier, since financial-aid refuses an end in the future (or `toDate` when later). That read serves both the income rules, which see only the incomes dated from
   `fromDate` to `toDate`, and the studiehjälp September rule. It is the read of steps 3 and 4, so a failure is
   retried and becomes a read failure on the last attempt; the warning is never dropped by a passing error. The
   a-kassors' answers and the day-check facts come from the same wider read.

Only `ssbtekError` becomes a process variable. The SSBTEK data and the classification leave as the body of the call
to care-management.

The step takes the 20-minute lock every worker takes, which a large household can outlive, see
[operaton/external-tasks.md](../operaton/external-tasks.md#locks). A client error (4xx) from financial-aid refuses
the request this service sent: financial-aid answers one only to a request it cannot take, such as a malformed
personal number or a `toDate` after today, never for the person or SSBTEK. A retry would send the same request, so it
raises an incident at once. A server error, a timeout and an answer without content count as a read that throws in
step 4: they are retried, and on the last attempt they become a read failure, not an incident.

The service logs a failed read by its description, see `FailureDescription`, never the exception itself: a client's
message holds the URL it called, and the URL holds the personal number.

A client error does not count against the `financial-aid` circuit breaker, which takes no effect at all, see the root
README.

TODO: the two decisions are published without a tenant today, so every evaluation in `DRAKEL` fails. A run with an
income to classify raises an incident until they are published there, see [todo/deploy.md](../todo/deploy.md).
