# 0009 Process steps call Lifecare themselves

**Status:** accepted, 2026-12-02

## Context

Three steps reached Lifecare FamilyCare through api-service-caremanagement: the payment status
(`POST …/financial-assistance/payment-status`), the actualisation (`POST …/financial-assistance/actualisation`) and the
Lifecare part of the income basis (`POST …/calculation/prepare`). care-management then held two kinds of Lifecare work:
what the caseworker does through Draken, and what the process does on its own. Each process rule about Lifecare lived in
care-management, out of reach of the models it served.

## Decision

- The process owns its integration with Lifecare. This service calls api-service-lifecare-integrator for what a step
  needs and reports back to care-management only what care-management keeps on the errand: the Lifecare service id,
  the payment ids, the actualisation as a `Decision(ACTUALISATION)`, the caseworker.
- care-management keeps its Lifecare integration for the caseworker's work in Draken.
- Lifecare keys come only from care-management's errand or from what this service found for that errand, never from a
  process variable. The person is the process's `applicant` party id.
- The payment status and the actualisation move now. The daily income basis stays with care-management: its Lifecare
  reads feed care-management's own rules, draft and sync table, and which of them move needs a decision of its own.
- lifecare-integrator logs each access. This service logs nothing on the errand in care-management. Every call carries
  `X-Sent-By` and the errand id in `X-Errand-Id`.

## Consequences

- care-management has to add the calls this service writes back with (service id, payment ids, actualisation
  request, a 409 on an actualisation id held by another errand), and can then drop `actualisation` and
  `payment-status`. Until it has, the steps run only against WireMock.
- Until lifecare-integrator logs each call with the caller and the errand, nothing records the process's Lifecare
  access per errand. care-management did before, so the steps should not go live before that.
- The payment deadline needs a calendar of working days in this service.

