# 0013 A step that runs on reports twice, a start only a wait

**Status:** accepted, 2026-12-02

## Context

[0007](0007-report-process-state-to-care-management.md) reports each process's state to api-service-caremanagement.
care-management counts a step as working until its task reports a second time. When the next step reports RUNNING
before that, it warns of concurrent tasks. A start or a message that leads straight on to a step used to report
RUNNING as well, and then the step reported RUNNING again.

## Decision

- A worker that completed its task, while the instance runs on to a step or a timer, reports RUNNING at its own task
  once more.
- A start reports only WAITING, when the new instance waits at a message. One that runs on to a step reports nothing;
  the step reports RUNNING itself. A correlated message reports only COMPLETED or WAITING, for the same reason.

## Consequences

- One more report per step that runs on.
- The second RUNNING exists only for care-management's counting rule. If care-management changes that rule, the
  report can go.
- care-management learns the instance id of a process that starts on a step from that step's first report, not from
  the start. A dropped report delays it until the next one.

