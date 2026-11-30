# pw-drakel

pw-drakel runs the external task workers behind the processes for financial assistance (ekonomiskt bistånd) errands
in the process engine Operaton. It is the counterpart of pw-alkt, which does the same for alcohol and tobacco permits.

The service has no REST endpoints of its own and deploys nothing yet. It polls Operaton's `/engine-rest` for
external tasks, runs the worker that subscribes to the task's topic, and completes the task or reports the failure.
How workers retry, raise incidents and skip steps is described in [docs/architecture.md](docs/architecture.md).

## Run it locally

1. Start an Operaton engine on port 8080:

   ```
   docker run -d -p 8080:8080 operaton/operaton:2.1.3
   ```
2. Start the service. It listens on port 8081 and polls `http://localhost:8080/engine-rest`:

   ```
   mvn spring-boot:run
   ```

Unit tests run with `mvn test`. The engine needs no authentication yet.

## Configuration

|                     Key                     |               Default               |                                                             Meaning                                                              |
|---------------------------------------------|-------------------------------------|----------------------------------------------------------------------------------------------------------------------------------|
| `spring.application.name`                   | `pw-drakel`                         | The service name, also used as the OpenAPI name and title                                                                        |
| `server.port`                               | `8081`                              | HTTP port of the service                                                                                                         |
| `camunda.bpm.client.base-url`               | `http://localhost:8080/engine-rest` | Operaton's REST API, which the external task client fetches and completes tasks against                                          |
| `camunda.bpm.client.async-response-timeout` | `5000`                              | Milliseconds a fetch waits for a task to appear (long polling). Short, so a shutdown and a retried task are not held up for long |
| `camunda.bpm.client.backoff.initTime`       | `500`                               | Milliseconds the client waits after the first failed fetch. Required, the service does not start without it                      |
| `camunda.bpm.client.backoff.factor`         | `2`                                 | What the wait is multiplied by for each further failed fetch in a row. Required                                                  |
| `camunda.bpm.client.backoff.maxTime`        | `15000`                             | The longest wait in milliseconds between failed fetches. Required                                                                |
| `camunda.worker.max.retries`                | `3`                                 | How many times a task runs before a failure becomes an incident                                                                  |
| `camunda.worker.retry.timeout`              | `10000`                             | Milliseconds before a failed task is retried                                                                                     |

A successful fetch, with or without tasks, resets the backoff, so the client only waits after errors.

## Status

[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_pw-drakel&metric=alert_status)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_pw-drakel)

TODO: confirm the SonarCloud project key.

Copyright (c) 2023 Sundsvalls kommun
