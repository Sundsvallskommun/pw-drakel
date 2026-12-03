# 0010 SSBTEK stays with the process, the income threshold with care-management

**Status:** accepted, 2026-12-01

## Context

SSBTEK is read for two readers: the process, which prepares the renewal's income basis every day, and the
caseworker, who looks at it in Draken through api-service-caremanagement. The change warnings compare the incomes with
the previous normberäkning, which care-management reads from Lifecare, by the thresholds in `Decision_inkomstTroskel`.
This service had its own copy of that comparison next to care-management's; this decision removes it.

## Decision

- The process reads SSBTEK itself, through api-service-financial-aid, on every run of `PrepareIncomeBasisTask`. It
  gets the household's personal numbers from care-management's `household-identifiers` on each run. It classifies the
  incomes with `Decision_inkomstRalista` and the a-kassor's answers with `Decision_ssbtekSvarKvalitet`, the only
  decisions this service evaluates.
- care-management keeps its SSBTEK view for the caseworker and the `household-identifiers` call.
- The threshold comparison belongs to care-management, which holds the previous normberäkning and is the only caller
  of `Decision_inkomstTroskel`. This service sends only the studiehjälp September warning in `changeWarnings`.

## Consequences

- Two services read SSBTEK for the same errand, at different times, so the caseworker's view and the process's basis
  can differ.
- A change to `Decision_inkomstTroskel` or to how incomes are compared is care-management's alone.
- Moving the comparison here would need the previous normberäkning from Lifecare, which is part of the daily income
  basis that the later [0009](0009-process-steps-call-lifecare.md) left with care-management.

