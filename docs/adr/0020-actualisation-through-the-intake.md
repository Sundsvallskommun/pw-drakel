# 0020 The actualisation through the integrator's intake

**Status:** accepted, 2026-12-18. Narrows step 3 to 5 of the create step in
[0017](0017-actualisation-in-two-steps.md); the two steps stay.

## Context

The create step read the applicant's services, the user directory and Lifecare's proposal, found the caseworker,
turned the configured catalogue names into ids and created the actualisation: four calls to lifecare-integrator. The
logic was a port of care-management's, and the two copies had drifted apart. lifecare-integrator now offers one
operation, `POST …/actualisations/intake`, that takes the names and does the lookups, the caseworker included.

The old step fell back to the first offered entry when a configured name was missing from the catalogue, and only
logged a warning. The intake refuses such a name with 422 and creates nothing.

## Decision

- The create step calls the intake once with the applicant, the intake date, the four catalogue names and whether to
  link an existing case. It reads the actualisation, its service and the caseworker from the answer.
- A 422 raises an incident at once. Its text names the four names this service sent, which are its own configuration;
  the integrator's answer stays out of the incident like any other.
- The caseworker lookup's look-back and user limit are the integrator's, so this service no longer configures them.
- The guard against a second actualisation stays here: an `ACTUALISATION` decision on the errand still answers the step
  without a call.

## Consequences

- A configured name that does not match Lifecare's catalogue stops the step instead of creating an actualisation with
  the wrong entry. An operator corrects `lifecare.actualisation` or the catalogue and starts the errand again
  ([0016](0016-start-again-retries-the-stuck-step.md)).
- An actualisation type whose reason or from-who list is empty, or a catalogue without organisations, is now refused
  too, where the old step created the actualisation without that id. Whether the real catalogue has such a type is not
  known.
- The service cannot run against an integrator without the intake: every new actualisation would raise an incident.
- The read timeout of 150 seconds now covers the integrator's whole chain of Lifecare calls, not the create alone. If
  the integrator creates the actualisation after the service gave up, the retry creates a second one, so the
  integrator's slowest intake has to finish within it ([todo](../todo/lifecare-integrator.md)).

