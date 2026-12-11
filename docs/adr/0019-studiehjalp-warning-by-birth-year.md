# 0019 The studiehjälp warning by birth year, without a read from June

**Status:** accepted, 2026-12-11. Supersedes the October read part of
[0015](0015-comparison-period-per-person-october-read-once.md).

## Context

The studiehjälp September rule warned in an October application when studiehjälp was paid in June but not in
September. To see June, the applicant and every child were read from June 1 in October. The rule never fired:
financial-aid asks CSN only two months back from today, so an October read never held June. The wider read still
asked every other agency about the whole household from June, data no rule used.

## Decision

- Verksamheten (2026-12-11) dropped the check of the payments. An October application warns when someone in the
  household, the applicant, the co-applicant or any child, turns 18, 19 or 20 that year, counted on the birth year in
  the personal number alone.
- A person without a personal number, or with one whose birth year cannot be read, gives no warning.
- One warning per household. Its text is the property `october-rule.warning`, so verksamheten can change it without a
  release.
- October reads SSBTEK over the process's window like every other month.

## Consequences

- The warning also comes for a youth who has no studiehjälp. Verksamheten accepts that.
- The warning needs no SSBTEK data, so it is sent even when the step prepares a read failure.
- October reads less: no agency is asked about June and July any more.

