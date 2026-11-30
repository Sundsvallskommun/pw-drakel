# Authentication

How the service proves itself to the Operaton engine. Decided in [adr/0005](../adr/0005-oauth2-to-the-engine.md).

## Both clients, one registration

The service talks to the engine through two clients, and both send a bearer token from OAuth2 client credentials with
the registration `operaton`:

|                           Client                            |                                    Sends the token through                                     |
|-------------------------------------------------------------|------------------------------------------------------------------------------------------------|
| `OperatonClient` (Feign), which deploys the models          | `OperatonConfiguration`                                                                        |
| The external task client, which fetches and completes tasks | `OperatonExternalTaskAuthInterceptor`, registered by `OperatonExternalTaskClientConfiguration` |

The interceptor drops the cached token and fetches a new one before every request. WSO2 can reject a token before it
expires, and the external task client never sees the 401 that would let it fetch a new one. When no token can be
fetched, the request fails with an error that names the registration `operaton`.

## Which host

|                       Route                       |       Authentication       |        Used by this service        |
|---------------------------------------------------|----------------------------|------------------------------------|
| The engine's internal host in Drakel              | None, the token is ignored | Yes                                |
| WSO2, in later environments                       | The bearer token           | Yes, same configuration            |
| The public route, `operaton.drakel.sundsvall.dev` | Basic auth                 | No. Do not point the service at it |

The service fetches a token even where the engine ignores it, so the token endpoint has to answer everywhere,
locally too.

## Configuration

`config.operaton.base-url`, `config.operaton.token-uri`, `config.operaton.client-id` and
`config.operaton.client-secret`. All four are required, also to run the service locally. What each means is in the
root README.

## Code

- `src/main/java/se/sundsvall/drakel/integration/operaton/configuration/OperatonConfiguration.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/configuration/OperatonExternalTaskClientConfiguration.java`
- `src/main/java/se/sundsvall/drakel/integration/operaton/configuration/OperatonExternalTaskAuthInterceptor.java`

