# pw-drakel

pw-drakel runs the external task workers behind the processes for financial assistance (ekonomiskt bistånd) errands
in the process engine Operaton. It is the counterpart of pw-alkt, which does the same for alcohol and tobacco permits.

Its one endpoint takes errand events from api-service-caremanagement and starts, steers and ends the processes, see
[docs/architecture.md](docs/architecture.md#endpoints). At startup it deploys the BPMN models under `processmodels/`
to Operaton under tenant `DRAKEL`, see [docs/operaton/deployment.md](docs/operaton/deployment.md). It polls Operaton's
`/engine-rest` for external tasks, runs the worker that subscribes to the task's topic, and completes the task or
reports the failure. How tasks are fetched and locked, and how workers retry and raise incidents, is in
[docs/operaton/external-tasks.md](docs/operaton/external-tasks.md).

## Run it locally

1. Start an Operaton engine on port 8080:

   ```
   docker run -d -p 8080:8080 operaton/operaton:2.1.3
   ```
2. Start the service against the engine. It listens on port 8081:

   ```
   CONFIG_OPERATON_BASE_URL=http://localhost:8080/engine-rest \
   CONFIG_OPERATON_TOKEN_URI=<token endpoint> CONFIG_OPERATON_CLIENT_ID=<id> CONFIG_OPERATON_CLIENT_SECRET=<secret> \
   CONFIG_CARE_MANAGEMENT_BASE_URL=<care-management url> CONFIG_CARE_MANAGEMENT_TOKEN_URI=<token endpoint> \
   CONFIG_CARE_MANAGEMENT_CLIENT_ID=<id> CONFIG_CARE_MANAGEMENT_CLIENT_SECRET=<secret> \
   CONFIG_FINANCIAL_AID_BASE_URL=<financial-aid url> CONFIG_FINANCIAL_AID_TOKEN_URI=<token endpoint> \
   CONFIG_FINANCIAL_AID_CLIENT_ID=<id> CONFIG_FINANCIAL_AID_CLIENT_SECRET=<secret> \
   CONFIG_LIFECARE_INTEGRATOR_BASE_URL=<lifecare-integrator url> CONFIG_LIFECARE_INTEGRATOR_TOKEN_URI=<token endpoint> \
   CONFIG_LIFECARE_INTEGRATOR_CLIENT_ID=<id> CONFIG_LIFECARE_INTEGRATOR_CLIENT_SECRET=<secret> \
   mvn spring-boot:run
   ```

The local engine ignores the token, but the service fetches one before it deploys, so the token endpoint has to
answer.

Unit tests run with `mvn test`. `mvn verify` also runs the integration tests under `src/integration-test`, which start
an Operaton container through Testcontainers, so Docker must be running. They drive each process from its start event
to its end through the errand event endpoint, with WireMock in place of care-management, financial-aid and lifecare-integrator.

## Configuration

|                        Key                        |                   Default                   |                                                                                                                    Meaning                                                                                                                    |
|---------------------------------------------------|---------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `spring.application.name`                         | `pw-drakel`                                 | The service name, also used as the OpenAPI name and title                                                                                                                                                                                     |
| `server.port`                                     | `8081`                                      | HTTP port of the service                                                                                                                                                                                                                      |
| `config.operaton.base-url`                        |                                             | Operaton's `/engine-rest`, which the external task client fetches and completes tasks against. Required                                                                                                                                       |
| `camunda.bpm.client.async-response-timeout`       | `5000`                                      | Milliseconds a fetch waits for a task to appear (long polling). Short, so a shutdown and a retried task are not held up for long                                                                                                              |
| `camunda.bpm.client.backoff.initTime`             | `500`                                       | Milliseconds the client waits after the first failed fetch                                                                                                                                                                                    |
| `camunda.bpm.client.backoff.factor`               | `2`                                         | What the wait is multiplied by for each further failed fetch in a row                                                                                                                                                                         |
| `camunda.bpm.client.backoff.maxTime`              | `15000`                                     | The longest wait in milliseconds between failed fetches                                                                                                                                                                                       |
| `camunda.worker.max.retries`                      | `3`                                         | How many times a failed task is retried before it becomes an incident, the first run not counted                                                                                                                                              |
| `camunda.worker.retry.timeout`                    | `10000`                                     | Milliseconds before a failed task is retried                                                                                                                                                                                                  |
| `config.operaton.token-uri`                       |                                             | Token endpoint for the OAuth2 registration `operaton`. Required                                                                                                                                                                               |
| `config.operaton.client-id`                       |                                             | Client id of the registration `operaton`. Required                                                                                                                                                                                            |
| `config.operaton.client-secret`                   |                                             | Client secret of the registration `operaton`. Required, secret                                                                                                                                                                                |
| `config.care-management.base-url`                 |                                             | api-service-caremanagement, where the workers update the errands. Required                                                                                                                                                                    |
| `config.care-management.token-uri`                |                                             | Token endpoint for the OAuth2 registration `care-management`. Required                                                                                                                                                                        |
| `config.care-management.client-id`                |                                             | Client id of the registration `care-management`. Required                                                                                                                                                                                     |
| `config.care-management.client-secret`            |                                             | Client secret of the registration `care-management`. Required, secret                                                                                                                                                                         |
| `integration.care-management.url`                 | `${config.care-management.base-url}`        | api-service-caremanagement                                                                                                                                                                                                                    |
| `integration.care-management.connectTimeout`      | `5`                                         | Seconds                                                                                                                                                                                                                                       |
| `integration.care-management.readTimeout`         | `20`                                        | Seconds                                                                                                                                                                                                                                       |
| `config.financial-aid.base-url`                   |                                             | api-service-financial-aid, which reads SSBTEK for the income basis. Required                                                                                                                                                                  |
| `config.financial-aid.token-uri`                  |                                             | Token endpoint for the OAuth2 registration `financial-aid`. Required                                                                                                                                                                          |
| `config.financial-aid.client-id`                  |                                             | Client id of the registration `financial-aid`. Required                                                                                                                                                                                       |
| `config.financial-aid.client-secret`              |                                             | Client secret of the registration `financial-aid`. Required, secret                                                                                                                                                                           |
| `integration.financial-aid.url`                   | `${config.financial-aid.base-url}`          | api-service-financial-aid                                                                                                                                                                                                                     |
| `integration.financial-aid.connectTimeout`        | `5`                                         | Seconds                                                                                                                                                                                                                                       |
| `integration.financial-aid.readTimeout`           | `30`                                        | Seconds. SSBTEK asks several agencies per read                                                                                                                                                                                                |
| `config.lifecare-integrator.base-url`             |                                             | api-service-lifecare-integrator, through which the service reads and writes Lifecare. Required                                                                                                                                                |
| `config.lifecare-integrator.token-uri`            |                                             | Token endpoint for the OAuth2 registration `lifecare-integrator`. Required                                                                                                                                                                    |
| `config.lifecare-integrator.client-id`            |                                             | Client id of the registration `lifecare-integrator`. Required                                                                                                                                                                                 |
| `config.lifecare-integrator.client-secret`        |                                             | Client secret of the registration `lifecare-integrator`. Required, secret                                                                                                                                                                     |
| `integration.lifecare-integrator.url`             | `${config.lifecare-integrator.base-url}`    | api-service-lifecare-integrator                                                                                                                                                                                                               |
| `integration.lifecare-integrator.connectTimeout`  | `5`                                         | Seconds                                                                                                                                                                                                                                       |
| `integration.lifecare-integrator.readTimeout`     | `90`                                        | Seconds. An attachment upload onto an actualisation has taken about 40                                                                                                                                                                        |
| `lifecare.actualisation.type`                     | `Ek Återansökan Digital Ekonomiskt bistånd` | Lifecare's actualisation type for a renewal or supplementary application. Its accepted service types also pick the applicant's financial assistance service                                                                                   |
| `lifecare.actualisation.newApplicationType`       | `EK Nyansökan Digital Ekonomiskt bistånd`   | Lifecare's actualisation type for a new application                                                                                                                                                                                           |
| `lifecare.actualisation.fromWho`                  | `Den enskilde`                              | Lifecare's from-who entry for an actualisation                                                                                                                                                                                                |
| `lifecare.actualisation.reason`                   | `Ekonomiskt bistånd`                        | Lifecare's reason entry for an actualisation                                                                                                                                                                                                  |
| `lifecare.actualisation.organisation`             | `Ekonomiskt bistånd`                        | Lifecare's organisation for an actualisation                                                                                                                                                                                                  |
| `lifecare.actualisation.caseworkerLookbackMonths` | `36`                                        | Months back from the intake date in which the applicant's open service names the caseworker                                                                                                                                                   |
| `lifecare.actualisation.usersLimit`               | `1000`                                      | How many Lifecare users are read to find the caseworker by name                                                                                                                                                                               |
| `integration.operaton.url`                        | `${config.operaton.base-url}`               | Operaton's `/engine-rest`, which the deployment calls                                                                                                                                                                                         |
| `integration.operaton.connectTimeout`             | `5`                                         | Seconds                                                                                                                                                                                                                                       |
| `integration.operaton.readTimeout`                | `20`                                        | Seconds                                                                                                                                                                                                                                       |
| `process-engine.deployment.autoDeployEnabled`     | `true`                                      | `false` deploys nothing at startup                                                                                                                                                                                                            |
| `process-engine.deployment.processes`             | One entry                                   | What is deployed: `name`, `tenant` (`DRAKEL`), and the resource patterns. `dmnResourcePattern` and `formResourcePattern` point at `classpath*:processmodels/*.dmn` and `*.form`, where no file may be kept: DMN is published from the modeler |

A successful fetch, with or without tasks, resets the backoff, so the client only waits after errors.

## Status

[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_pw-drakel&metric=alert_status)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_pw-drakel)

TODO: confirm the SonarCloud project key.

Copyright (c) 2023 Sundsvalls kommun
