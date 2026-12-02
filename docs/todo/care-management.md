# To do: care-management

## Generate the draft calls from care-management's contract

`CareManagementClient` calls `PUT …/lifecare/service`, `POST …/lifecare/payments/claims`, `PUT …/lifecare/payments`,
`GET …/actualisations/{actualisationId}/errand` and `POST …/actualisation-request` with the hand-written records
`LifecareServiceLink`, `LifecarePaymentIds`, `LifecarePaymentClaims` and `ActualisationHolder`, and expects a 409 from
`POST …/decisions` for an actualisation another errand holds. care-management's contract has none of it yet, see
[integrations/care-management.md](../integrations/care-management.md#draft-contract). Until it has, these steps work
only against WireMock.

Done when `src/main/resources/integrations/care-management.yaml` is copied from a care-management contract with the
calls, the records are replaced by the generated models, and the Draft marks are gone from the documentation.
