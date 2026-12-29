# Changelog

Every change to the service, newest date first. One short line per change.

## 2026-12-29

- Send the applicant's party id with each document archived to a Lifecare actualisation, which lifecare-integrator will require.
- Take care-management's contract from its main branch, which now holds the call that records the actualisation on the errand.

## 2026-12-28

- Raise the read timeout towards lifecare-integrator to 150 seconds.

## 2026-12-18

- Create the Lifecare actualisation with lifecare-integrator's intake operation, and raise an incident for a catalogue name Lifecare lacks instead of falling back to the first offered entry.
- Remove the properties lifecare.actualisation.caseworkerLookbackMonths and lifecare.actualisation.usersLimit.

## 2026-12-11

- Raise an incident at once on any client error from financial-aid instead of retrying it as a failed SSBTEK read.
- Count an income agency that financial-aid reports as failed as an SSBTEK read failure instead of as no incomes.
- Rename the renewal process to rakel-ekonomiskt-bistand-ateransokan, to be deployed together with api-service-caremanagement.
- Warn in an October application when someone in the household turns 18 to 20 that year, instead of comparing studiehjälp payments in June and September, and stop reading SSBTEK from June in October.

## 2026-12-09

- Raise an incident at once when the income basis step gets a fromDate or toDate that is not a date.

## 2026-12-07

- Split the actualisation into a create step and a record step, and record it in api-service-caremanagement with one call.
- Check only the payments linked to the errand for the payment status, and stop setting the Lifecare service and linking payments on the errand.

## 2026-12-03

- Send the errand id to api-service-lifecare-integrator in X-Reference instead of X-Errand-Id.

## 2026-12-02

- Name PROCESS among the event subtypes in the API description.
- Give a step on an incident a new attempt when the errand is started again (UPDATE with subtype PROCESS).
- Name the process steps in English; deploying the models gives new definition versions.
- Lay out the Slack incident alert on several lines, with the errand and the step's name.
- Alert Slack through api-service-messaging when a step raises an incident.
- Correct the step descriptions in the process models; deploying them gives new definition versions.
- Leave out an actualisation another errand holds before adopting one from an earlier attempt, and record the adoption before archiving.
- Record the actualisation decision after the service and the caseworker, as the step's last write.
- Raise an incident when api-service-caremanagement refuses the Lifecare service the payment status step found.
- Leave out the payments another errand holds before counting the unpaid ones, and link the paid ones in one call.
- Lock every step for 20 minutes instead of 15.
- Read SSBTEK only for the co-applicant the process names, and list one without a personal number as unhandled.
- Fill in a benefit from the comparison period per household member, not across the household.
- Read SSBTEK once in October, from June, for both the income rules and the studiehjälp September rule.
- Raise an incident at once when api-service-financial-aid refuses access with 401 or 403.
- Log a failed step or SSBTEK read without the exception's message, which can carry a personal number.
- Rework the income basis step to read its application month like the other steps.
- Refuse an errand event with an unknown event type or decision with a 400 that names the allowed values.
- Refuse an errand event whose process key matches no process with 422 on every event but a delete, not only on a start.
- Correlate an errand event's message to each running instance of the errand and report each one it reached.
- Give a step stuck on an incident its new attempt before correlating the decision, which then answers 409.
- Answer 502 when the process to start is not deployed in tenant DRAKEL.
- Delete the extra instance when two deliveries of a start both started one.
- Report nothing after a start that runs on to a step; the step reports RUNNING itself.
- Report the instance's state when a worker finds its task gone.
- Raise an incident when the engine refuses to complete a task.
- Create the actualisation in Lifecare through api-service-lifecare-integrator instead of api-service-caremanagement.
- Read the payment status from Lifecare through api-service-lifecare-integrator instead of api-service-caremanagement.
- Add the api-service-lifecare-integrator client, sending the errand id on every call.

## 2026-12-01

- Leave the income threshold warnings to api-service-caremanagement; send only the Studiehjälp September warning.
- Drop the signal event from the errand events endpoint; a SIGNAL subtype is now ignored like any unknown subtype.
- Generate the api-service-caremanagement client from that service's latest contract.
- Log a step failure that is retried as a warning, not an error.
- Report a completed step to api-service-caremanagement when the process runs on, so it sees no concurrent steps.
- Generate the api-service-caremanagement client from that service's own contract.
- Report a process's state to the errand of its business key.
- Keep the payment status step locked through its calls and reports.
- Rework names, comments and tests after the second review.
- Report each process's state to api-service-caremanagement.
- Report the status another service answered in an incident, not one it quoted.
- Leave a step that ran but could not be completed to its lock instead of running it again.
- Retry a decision evaluation the engine refused for another reason than the request.
- Raise an incident at once for a blank or mistyped process variable.
- Refuse a decision event without its decision and a signal event without its signal name, whether or not a process runs.
- Rework workers, event handling, income basis and income rules for readability.
- Retry an empty answer from api-service-financial-aid instead of reading it as no incomes.
- Rework failure handling, start variable checks and comments for readability.
- Raise an incident at once when care-management names no personal number for the applicant.
- Add an endpoint for errand events that starts, steers and ends the financial assistance processes.
- Deploy the financial assistance processes for new, supplementary and renewal applications under tenant DRAKEL, with this service's topics.

## 2026-11-30

- Prepare the income basis from SSBTEK through the process, topic PrepareIncomeBasisTask.
- Notify the errand's caseworker from the process, topic CreateErrandNotificationTask.
- Check whether the errand's payments have gone out, topic CheckPaymentStatusTask.
- Create the errand's actualisation in Lifecare through api-service-caremanagement, topic CreateActualisationTask.
- Update the errand in api-service-caremanagement from the process, topic UpdateErrandTask.
- Fetch external tasks only in tenant DRAKEL, with an OAuth2 token on every request.
- Deploy the BPMN models under processmodels/ to Operaton under tenant DRAKEL at startup.
- Turn the template-camunda copy into pw-drakel, with an external task client against Operaton and a base for workers.

