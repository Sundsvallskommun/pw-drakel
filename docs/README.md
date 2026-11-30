# Documentation

Getting started and configuration are in the [root README](../README.md). Changes are listed in the
[changelog](../CHANGELOG.md).

|                                                   Document                                                   |                                         Covers                                          |
|--------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------|
| [architecture.md](architecture.md)                                                                           | Components, cross-cutting rules, the rules every DMN decision follows                   |
| [dmn/rakel-ekonomiskt-bistand-decision.md](dmn/rakel-ekonomiskt-bistand-decision.md)                         | Income classification and threshold, expense rules, housing cost change, default caseworker |
| [dmn/rakel-eb-ateransokan.md](dmn/rakel-eb-ateransokan.md)                                                   | Warnings from a renewal application's answers and from the previous normberäkning       |
| [dmn/rakel-eb-periodkontroll.md](dmn/rakel-eb-periodkontroll.md)                                             | The day check of day-benefit payments                                                   |
| [dmn/rakel-eb-svarskvalitet.md](dmn/rakel-eb-svarskvalitet.md)                                               | How far an organisation's SSBTEK answer can be trusted                                  |
| [adr/0001-bpmn-in-repository-dmn-in-modeler.md](adr/0001-bpmn-in-repository-dmn-in-modeler.md)               | BPMN lives here and deploys at startup, DMN is edited in the modeler                    |
| [adr/0002-tenant-drakel.md](adr/0002-tenant-drakel.md)                                                       | Processes and decisions deploy under tenant `DRAKEL`                                    |
| [adr/0003-own-workers-and-topic-names.md](adr/0003-own-workers-and-topic-names.md)                           | This service runs the five workers, with topic names of its own                         |

Ownership, environments and contacts: Confluence. TODO: link to the service page.
