# External tasks

How the service fetches, locks and runs the external tasks of its processes, and what happens when a worker fails.
The numbers are the defaults in `application.yaml` and in the client library, Camunda's
`camunda-external-task-client` 7.24.0, which pw-alkt uses against Operaton as well.

## The fetch loop

One thread in the client runs a loop:

1. It sends one `fetchAndLock` request covering every topic a worker subscribes to, and asks for at most 10 tasks.
2. It runs the fetched tasks one after the other, on the same thread, each with the worker of its topic.
3. It asks again.

A task is never run in parallel with another task of the same service instance.

## Long polling

`camunda.bpm.client.async-response-timeout` is 5000 ms. The engine holds the fetch open until a task appears or the
5 seconds are up, so a new task is picked up at once without the client asking over and over. The timeout is short
on purpose: it bounds how long a shutdown waits for an open fetch, and how late a retried task is picked up, since a
retry that comes due wakes no open fetch.

## Locks

The engine locks each fetched task for as long as the subscription asks. The client library asks for 20 seconds unless
the subscription sets a lock duration, and every worker here sets one, see below. Until the lock runs out no other
client can fetch the task.

The tasks of one fetch run in sequence, so a task waits for the ones before it. When they are slow, its lock can run
out before it starts, and another instance of the service can fetch and run it as well. A run can also outlive the
default lock by itself: besides the step's own calls, it reports the process's state to care-management before and
after the step. Every worker therefore subscribes with the lock duration
`AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS`, 20 minutes, the status steps included. That
covers every call and report of the run timing out, so a step that writes outside the process does not run twice.
For the actualisation, the payment status, the notification and the status steps the number of calls is fixed, and
the worst of them is the actualisation's create step: four calls to lifecare-integrator of up to 95 seconds each (5 to
connect, 90 to read), about six minutes, then its calls to care-management and the reports before and after the step.

`PrepareIncomeBasisTask` is not bounded that way. It reads SSBTEK once per person in the household, up to 35 seconds
each (5 to connect, 30 to read), and evaluates a decision once per income and per a-kassa answer, up to 25 seconds
each. A large household whose calls all time out can outlive the 20 minutes, and the step can then run twice and
post the income basis twice, see [todo/ssbtek.md](../todo/ssbtek.md).

## Backoff

The client waits only after a fetch that failed, such as an engine that did not answer: 500 ms after the first, twice
as long after each further failure in a row, at most 15 seconds (`camunda.bpm.client.backoff`, `BackoffConfiguration`).
A fetch that succeeds, with or without tasks, resets the wait.

## Tenant and topics

`TenantAwareSubscriptions` scopes every subscription to tenant `DRAKEL`, so the service only fetches tasks of its own
processes. The filter does not keep other workers away: api-service-operaton's workers fetch from every tenant, so
this service's topics have names of their own, see [adr/0003](../adr/0003-own-workers-and-topic-names.md).

The worker id is the client's default, the host name followed by a UUID.

## When a worker fails

`AbstractTaskWorker` runs each task under the request id in the process variable `requestId`, or a new one when the
process has none. A worker returns the variables to complete the task with. What it throws decides what happens:

|    The worker throws    |                                                                                      What the engine is told                                                                                       |
|-------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `NonRetryableException` | A failure with no retries left, so the engine raises an incident at once                                                                                                                           |
| Any other exception     | A failure with one retry fewer. The first failure leaves `camunda.worker.max.retries`, and the engine waits `camunda.worker.retry.timeout` before the next run. At 0 the engine raises an incident |

With the defaults a task runs four times, ten seconds apart, before it becomes an incident. The failure message is
the incident's text in the engine: a description of the failure, the attempt number and the request id, such as
`ServerProblem 502 from care-management (remote 503 Service Unavailable). Attempt 2 of 4, x-request-id 0b6c2f6e-…`.
`FailureDescription` builds the description. It keeps the text of our own exceptions but leaves out what another
service answered, since there is no telling what that holds. The service logs a failure it retries at warning level,
and a `NonRetryableException` and the incident at error level. The incident also goes to Slack through
api-service-messaging, after the FAILED report below. A failed alert is only logged, see
[integrations/messaging.md](../integrations/messaging.md).

Once the engine has been told, the failure is also reported to care-management, RETRYING while retries remain and
FAILED for the incident, with the same message. A worker also reports RUNNING before its step runs, and COMPLETED,
the wait state or RUNNING again after it completed the task, see
[integrations/care-management.md](../integrations/care-management.md#process-reports).

When the engine answers that the task is gone, at completion or when it is told about a failure,
because the process was cancelled or another worker took the task after the lock ran out, the service logs it and
reports the instance's state as after a correlated message: COMPLETED when it has ended, the wait state when it waits,
nothing when it runs on. A withdrawal that raced the step thus does not leave care-management on the step's RUNNING.

When the engine refuses the completion (`BadRequestException`, or `EngineException` for an error inside the engine),
the service logs it at error level and raises an incident at once, since waiting for the lock would only have the
completion refused again. That goes through `FailureHandler` like any other incident, so care-management gets a
FAILED report, after the RUNNING the worker sent before the step. When completing fails because the connection was lost or for an unknown transport error,
the service logs it at error level and does not tell the engine: the completion may have reached it, and a reported
failure would run the step again at once. The step runs again only once its lock has run out.

## Code and configuration

- `src/main/java/se/sundsvall/drakel/businesslogic/worker/AbstractTaskWorker.java`
- `src/main/java/se/sundsvall/drakel/businesslogic/handler/FailureHandler.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/TenantAwareSubscriptions.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/configuration/BackoffConfiguration.java`
- `camunda.bpm.client` and `camunda.worker` in `application.yaml`. What each key means is in the root README.

