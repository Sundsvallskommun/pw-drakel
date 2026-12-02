# Documentation

Getting started and configuration are in the [root README](../README.md). Changes are listed in the
[changelog](../CHANGELOG.md).

|                                                    Document                                                    |                                                    Covers                                                     |
|----------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------|
| [architecture.md](architecture.md)                                                                             | Components, cross-cutting rules, the rules every DMN decision follows                                         |
| [processes/rakel-ekonomiskt-bistand.md](processes/rakel-ekonomiskt-bistand.md)                                 | The renewal application: income basis, daily loop, decision, payment                                          |
| [processes/rakel-ekonomiskt-bistand-nyansokan.md](processes/rakel-ekonomiskt-bistand-nyansokan.md)             | The new application: status, actualisation, decision, payment                                                 |
| [processes/rakel-ekonomiskt-bistand-tillaggsansokan.md](processes/rakel-ekonomiskt-bistand-tillaggsansokan.md) | The supplementary application, the same steps as the new application                                          |
| [integrations/care-management.md](integrations/care-management.md)                                             | api-service-caremanagement: the five workers' calls, the process reports, authentication, the actor header    |
| [integrations/financial-aid.md](integrations/financial-aid.md)                                                 | api-service-financial-aid: reading SSBTEK, and how the income basis is prepared                               |
| [integrations/lifecare-integrator.md](integrations/lifecare-integrator.md)                                     | api-service-lifecare-integrator: the Lifecare calls, the errand header, the timeouts                          |
| [todo/care-management.md](todo/care-management.md)                                                             | care-management work not done yet: the draft calls this service makes                                         |
| [todo/lifecare-integrator.md](todo/lifecare-integrator.md)                                                     | lifecare-integrator work not done yet: the contract copy, the OAuth2 client, logging each call                |
| [todo/deploy.md](todo/deploy.md)                                                                               | Deployment work not done yet: old definitions out of the engine, the income decisions under `DRAKEL`          |
| [todo/ssbtek.md](todo/ssbtek.md)                                                                               | SSBTEK work not done yet: which agency errors count as a read failure                                         |
| [todo/process-models.md](todo/process-models.md)                                                               | Process model work not done yet: documentation texts that describe the old paths                              |
| [operaton/deployment.md](operaton/deployment.md)                                                               | How the BPMN models reach the engine, and how the DMN decisions do                                            |
| [operaton/process-instances.md](operaton/process-instances.md)                                                 | Starting, correlating and deleting process instances, and what an engine refusal becomes                      |
| [operaton/authentication.md](operaton/authentication.md)                                                       | The OAuth2 token on both clients, and which route to the engine                                               |
| [operaton/external-tasks.md](operaton/external-tasks.md)                                                       | Long polling, the fetch loop, locks, backoff, tenant filter, and what a failing worker does                   |
| [dmn/rakel-ekonomiskt-bistand-decision.md](dmn/rakel-ekonomiskt-bistand-decision.md)                           | Income classification and threshold, expense rules, housing cost change, default caseworker                   |
| [dmn/rakel-eb-ateransokan.md](dmn/rakel-eb-ateransokan.md)                                                     | Warnings from a renewal application's answers and from the previous normberäkning                             |
| [dmn/rakel-eb-periodkontroll.md](dmn/rakel-eb-periodkontroll.md)                                               | The day check of day-benefit payments                                                                         |
| [dmn/rakel-eb-svarskvalitet.md](dmn/rakel-eb-svarskvalitet.md)                                                 | How far an organisation's SSBTEK answer can be trusted                                                        |
| [adr/0001-bpmn-in-repository-dmn-in-modeler.md](adr/0001-bpmn-in-repository-dmn-in-modeler.md)                 | BPMN lives here and deploys at startup, DMN is edited in the modeler                                          |
| [adr/0002-tenant-drakel.md](adr/0002-tenant-drakel.md)                                                         | Processes and decisions deploy under tenant `DRAKEL`                                                          |
| [adr/0003-own-workers-and-topic-names.md](adr/0003-own-workers-and-topic-names.md)                             | This service runs the five workers, with topic names of its own                                               |
| [adr/0004-processes-started-through-this-service.md](adr/0004-processes-started-through-this-service.md)       | caremanagement sends errand events, this service starts and steers the processes                              |
| [adr/0005-oauth2-to-the-engine.md](adr/0005-oauth2-to-the-engine.md)                                           | OAuth2 client credentials to the engine, on its internal host in Drakel                                       |
| [adr/0006-errand-events-from-care-management.md](adr/0006-errand-events-from-care-management.md)               | The event contract: start variables in the event, errand events rather than messages, retries with the sender |
| [adr/0007-report-process-state-to-care-management.md](adr/0007-report-process-state-to-care-management.md)     | Process state reports to care-management: status only, completion found in code, failures dropped             |
| [adr/0008-no-signal-events.md](adr/0008-no-signal-events.md)                                                   | Errand events have no `SIGNAL` subtype; one sent anyway is an unknown subtype                                 |
| [adr/0009-process-steps-call-lifecare.md](adr/0009-process-steps-call-lifecare.md)                             | The process calls Lifecare through lifecare-integrator and reports back to care-management                    |
| [adr/0010-ssbtek-with-the-process.md](adr/0010-ssbtek-with-the-process.md)                                     | The process reads SSBTEK itself; the income threshold comparison stays with care-management                   |
| [adr/0011-payment-deadline-computed-here.md](adr/0011-payment-deadline-computed-here.md)                       | The payment deadline is computed here, with a working-day calendar of this service's own                      |
| [adr/0012-write-order-in-the-lifecare-steps.md](adr/0012-write-order-in-the-lifecare-steps.md)                 | Idempotent writes first and the decision last; ask care-management who holds before adopting or linking       |
| [adr/0013-report-a-step-that-runs-on-twice.md](adr/0013-report-a-step-that-runs-on-twice.md)                   | A completed step that runs on reports RUNNING again; a start reports only a wait                              |
| [adr/0014-resolve-duplicate-starts-afterwards.md](adr/0014-resolve-duplicate-starts-afterwards.md)             | Two racing starts are resolved afterwards by keeping the instance with the lowest id                          |
| [adr/0015-comparison-period-per-person-october-read-once.md](adr/0015-comparison-period-per-person-october-read-once.md) | The comparison period fills in per person; SSBTEK is read once in October, from June            |

Ownership, environments and contacts: Confluence. TODO: link to the service page.
