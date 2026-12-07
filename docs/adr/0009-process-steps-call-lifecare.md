# 0009 Process steps call Lifecare themselves

**Status:** accepted, 2026-12-02. The calls care-management has to add are refined in
[0017](0017-actualisation-in-two-steps.md) and [0018](0018-payment-status-reads-linked-payments.md), which replace
[0012](0012-write-order-in-the-lifecare-steps.md). 0017 also lets the record step take Lifecare ids from variables
the create step wrote.

## Context

Three steps reached Lifecare FamilyCare through api-service-caremanagement: the payment status
(`POST …/financial-assistance/payment-status`), the actualisation (`POST …/financial-assistance/actualisation`) and the
Lifecare part of the income basis (`POST …/calculation/prepare`). care-management then held two kinds of Lifecare work:
what the caseworker does through Draken, and what the process does on its own. Each process rule about Lifecare lived in
care-management, out of reach of the models it served.

## Decision

- The process owns its integration with Lifecare. This service calls api-service-lifecare-integrator for what a step
  needs and reports back to care-management only what care-management keeps on the errand: the Lifecare service id,
  the payment ids, the actualisation as a `Decision(ACTUALISATION)`, and the caseworker this service found in Lifecare for the
  applicant's open service.
- care-management keeps its Lifecare integration for the caseworker's work in Draken.
- The Lifecare ids a step reads or writes by (service, payment and actualisation ids) come only from care-management's
  errand, or from what this service found in Lifecare in the same run for that errand's applicant. They are never
  taken from a process variable. The applicant is identified by the `applicant` party id, which care-management sets
  as a start variable ([0006](0006-errand-events-from-care-management.md)); it names the person, not a Lifecare record.
- The payment status and the actualisation move now. The Lifecare part of the daily income basis stays with
  care-management: `PrepareIncomeBasisTask` keeps posting to `…/calculation/prepare`, and care-management's Lifecare
  reads there feed its own rules, draft and sync table. Which of them move needs a decision of its own.
- Access is to be logged by lifecare-integrator, per call. This service logs nothing on the errand in
  care-management. Every call carries `X-Sent-By: pw-drakel; type=processEngine` and the errand id in `X-Reference`.

## Consequences

- care-management has to add the calls this service writes back with (service id, payment ids, actualisation
  request, a 409 on an actualisation id held by another errand), and can then drop `actualisation` and
  `payment-status`. Until it has, the steps run only against WireMock.
- Until lifecare-integrator logs each call with the caller and the errand, nothing records the process's Lifecare
  access per errand. care-management did before, so the steps should not go live before that.
- The payment deadline needs a calendar of working days in this service.

