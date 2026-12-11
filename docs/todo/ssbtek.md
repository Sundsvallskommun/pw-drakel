# To do: SSBTEK

## Settle which agency errors count as a read failure

`SsbtekAvailability.hasReadFailure` counts an SSBTEK answer as a read failure when the whole answer, or one of the
agencies the income rules read, carries an `error`: `fk` (Försäkringskassan, with Pensionsmyndigheten's payments),
`so` (the a-kassor) or `csn` (CSN). An error from any other agency, such as `af` (Arbetsförmedlingen), is no read
failure, and the income rules run on what was read. That is an assumption: verksamheten has not answered whether a
partial failure should count as a read failure. The agency keys are listed in
[integrations/financial-aid.md](../integrations/financial-aid.md#calls).

Done when verksamheten has answered and `SsbtekAvailability` follows the answer.

## Tell an agency error from an empty answer

financial-aid never sends an agency's `error`. An agency that answers SSBTEK with an error comes back as an empty
object, `{}`, in a 200, the same as an agency with nothing to report (`SSBTEKIntegration.mapResponse` and
`ResponseMapper` in api-service-financial-aid). So `SsbtekAvailability.hasReadFailure` never sees an agency error, and a
failed agency reads as "no incomes".

Done when financial-aid tells an agency error from an empty answer and `SsbtekAvailability` reads what it sends.

## Bound the run of the income step by its lock

`PrepareIncomeBasisTask` holds a 20-minute lock, but its calls grow with the household: one SSBTEK read per person
and one decision evaluation per income and per a-kassa answer, see
[operaton/external-tasks.md](../operaton/external-tasks.md#locks). When they all time out, a large household outlives
the lock, another instance of the service can fetch the task, and the income basis is posted twice.

Done when the longest possible run of the step fits inside its lock, by a longer lock, fewer or shorter calls, or a
limit on the run, and the documentation says which.
