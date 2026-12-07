# 0018 The payment status reads only the linked payments

**Status:** accepted, 2026-12-07. Supersedes the payment status part of
[0012](0012-write-order-in-the-lifecare-steps.md).

## Context

An errand with no payment linked made the payment status step look for one itself: it took the applicant's open
financial assistance service in Lifecare, set it on the errand, read the payments on it for the application month,
asked care-management which of them another errand held, and linked the paid rest to the errand. That covered
payments made in Lifecare without going through Draken. It needed three calls care-management did not have, and the
step raised an incident on the first of them.

Draken registers every payment and links it to the errand. A payment made only in Lifecare does not happen.

## Decision

- The step checks only the payments linked to the errand. The errand is paid when every one of them has a pay date in
  Lifecare.
- With none linked the errand is not paid yet, and the step waits and runs again as for an unpaid payment.
- The step writes nothing to care-management, and reads nothing in Lifecare but the applicant's payments.

## Consequences

- care-management needs no new call for the step, which uses only calls its contract has.
- A payment made in Lifecare without Draken is never found. The errand stays unpaid, and the caseworker is notified
  once the deadline has passed. If it starts to happen, it is handled then.
- Nothing sets the errand's Lifecare service but the actualisation's record step, so a new application, whose
  actualisation links no service, keeps none.

