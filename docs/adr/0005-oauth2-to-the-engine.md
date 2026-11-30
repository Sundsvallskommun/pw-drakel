# 0005 OAuth2 client credentials to the engine

**Status:** accepted, 2026-11-30

## Context

In the Drakel environment the services reach each other on internal hosts, and the engine there has no inbound
authentication. Basic auth sits only on the engine's public route, for people and scripts outside the environment.
pw-alkt reaches the engine through WSO2 with OAuth2 client credentials, as dept44 services reach every other service.

## Decision

This service calls the engine with OAuth2 client credentials, registration `operaton`, for both the REST client and
the external task client, as pw-alkt does. In the Drakel environment it uses the engine's internal host.

## Consequences

- The engine on the internal host ignores the bearer token, so the same code works in Drakel today and behind WSO2
  later. Only configuration changes between environments.
- Every environment needs a token endpoint and client credentials, also where the engine ignores the token.
- The public route's basic auth is not supported. Nothing in this service should be pointed at it.

