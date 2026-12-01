# To do: SSBTEK

## Settle which agency errors count as a read failure

`SsbtekAvailability.hasReadFailure` counts an SSBTEK answer as a read failure when the whole answer, or one of the
agencies the income rules read (`fk`, `so`, `csn`), carries an `error`. An error from any other agency, such as `af`,
is no read failure, and the income rules run on what was read. That is an assumption: verksamheten has not answered
whether a partial failure should count as a read failure.

Done when verksamheten has answered and `SsbtekAvailability` follows the answer.
