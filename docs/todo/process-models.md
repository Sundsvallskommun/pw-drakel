# To do: process models

## Bring the models' documentation texts up to date

The `documentation` texts in the three models under `src/main/resources/processmodels/` still describe the paths
before this service took over. They say that:

- care-management starts the process with `startProcessInstanceByKey` and correlates `PaymentDecisionReceived` and
  `ErrandWithdrawn` itself (`POST …/process-messages` to api-service-operaton). This service does both on
  care-management's errand events. Process level, `handlaggare_decision`, `subprocess_aterkallad` and
  `start_aterkallad` in all three models.
- the payment status step asks care-management, and the deadline is care-management's, "or at once when the grant has
  no decided payments". The step reads Lifecare through lifecare-integrator, and the deadline is computed here from the
  earliest `PAYMENT` decision, or today when there is none. Process level, `set_status_beviljad`,
  `check_payment_status` and `notify_payment_overdue` in all three models. `notify_payment_overdue` also names a
  co-caseworker, whom the worker does not notify.
- the actualisation goes "via careM → Lifecare FC". It goes through lifecare-integrator. `create_actualisation` in all
  three models.
- in the renewal, the income step reads SSBTEK for the applicant and the co-applicant. It reads the children as well,
  and evaluates `Decision_ssbtekSvarKvalitet`. `bered_inkomstunderlag` and the process level.
- in the renewal, `ssbtekError` is set by `evaluate-income-regelverk`, and `wait_loop` refers to `retry_ssbtek`. The
  variable comes from `PrepareIncomeBasisTask`, and the timer is `daily_retry`.

Done when every `documentation` text in the three models matches [processes/](../processes/).
