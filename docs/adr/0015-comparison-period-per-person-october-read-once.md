# 0015 The comparison period per person, one SSBTEK read in October

**Status:** accepted, 2026-12-02. The October read part is superseded by
[0019](0019-studiehjalp-warning-by-birth-year.md).

## Context

The income rules carry over the incomes of the control period, the month before the application month. A benefit
with no income there is filled in from the comparison period, two months before the application month. The process's
SSBTEK window, `fromDate` to `toDate`, covers both. The rules run over the whole household:
applicant, co-applicant and children. A benefit in one member's control period used to hide another member's
comparison period income of the same benefit.

The studiehjälp September rule warns in an October application when studiehjälp was paid in June but not in
September. The process's SSBTEK window does not reach back to June, so the rule had a read of its own. An error in
that read skipped the rule for the run, with nothing but a log line.

## Decision

- The comparison period fills in a benefit per person: the applicant, the co-applicant and each child are kept apart.
- In October the applicant and every child are read once, from June 1 of the same year, or `fromDate` when earlier,
  to the end of October or today when earlier, or `toDate` when later. The income rules see only the incomes dated from `fromDate` to `toDate`. The
  September rule sees the whole read. A failure of that read is a read failure like any other.

## Consequences

- A household where two members have the same benefit can get more incomes carried over than before.
- The October read is larger, but there is still one read per person and run.
- The warning is never lost to an error: a failed read fails the step, which the engine retries; on the last attempt
  the step posts a read failure to care-management and sets the process variable `ssbtekError`, which makes the
  renewal read again after 30 minutes instead of a day.
- The co-applicant is read over the process's window only, since the September rule looks at the applicant and the
  children.

