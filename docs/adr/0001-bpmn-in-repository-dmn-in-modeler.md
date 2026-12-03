# 0001 BPMN in this repository, DMN in the modeler

**Status:** accepted, 2026-11-30

## Context

The financial assistance processes ran from models that existed only in the engine. The repository they came from is
gone, and the copy handed over in api-team-overlamning was a working copy, not a source anyone built from. The
business edits the decision tables in the modeler, which publishes straight to the engine, and needs to keep doing
so without a release.

The process models change with the code: a new step needs a new worker, and a worker that changes its variables needs
the model to follow. The decision tables change with the rules for financial assistance, which the business owns.

## Decision

- The BPMN models live in this repository and deploy when the service starts. A change to a model goes through a
  pull request and a release, like code.
- The DMN decisions live in the modeler and the engine. This repository does not hold them. It states in
  [docs/dmn/](../dmn/) what each decision must take in and give back.
- Code evaluates a decision, from a worker or from api-service-caremanagement. A BPMN business rule task is used only
  when the inputs are already process variables and the result chooses the path through the process.

## Consequences

- The business changes a table without waiting for a release. A table that breaks the contract shows only when an
  errand runs, as a failed step, a missing warning or a default value, depending on the decision. Nothing in the build
  catches it.
- The contract in `docs/dmn/` is the only thing that ties the tables to the code. A change to what a caller sends or
  reads changes the contract in the same commit.
- The test cases for the tables stay outside this repository. Who runs them before a table is published is not
  settled here.
- The financial assistance decisions build on data in api-service-caremanagement and SSBTEK, run many times per
  errand, are needed outside the process, and do not choose a path. As process variables that data would pass the
  engine's 4000-character limit and stay in its history, which nothing prunes. None of today's decisions fits a
  business rule task.

