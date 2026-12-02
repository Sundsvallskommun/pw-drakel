# 0014 Duplicate starts are resolved afterwards

**Status:** accepted, 2026-12-02

## Context

A start looks for a running instance of the errand and starts one only when there is none, so the sender may deliver
a start again ([0006](0006-errand-events-from-care-management.md)). Two deliveries that arrive together can both find
none and both start one. This service has no database to lock on, and the engine does not keep a business key unique.

## Decision

After a start, `ProcessService` looks up the errand's instances of that process again. It keeps the instance with the
lowest id and deletes the others. A start whose own instance was deleted reports nothing.

## Consequences

- Both deliveries end up at the same instance without a lock or a database.
- A duplicate can run for a moment before it is deleted. Its first step only sets the errand's status, which the kept
  instance sets too. A worker that then finds its task gone reports the instance's state and stops.
- The lowest id is an arbitrary but stable choice. Any rule works as long as both deliveries pick the same instance.

