# auth-server

A local OAuth authorization server for [hello-world-http](../hello-world-http), built on Spring Authorization Server with the [mcp-security](https://github.com/spring-ai-community/mcp-security) module. It shows the login page and issues the tokens.

For local experiments only: the user and password are in plain text.

## Run

```bash
JAVA_HOME=/path/to/jdk-27 ./mvnw clean package
/path/to/jdk-27/bin/java -jar target/auth-server-0.0.1-SNAPSHOT.jar
```

It listens on `http://127.0.0.1:9000`. Log in with `user` / `password`.

## Configuration (`application.yaml`)

| Property | Value | Meaning |
|---|---|---|
| `server.address` | `127.0.0.1` | Only this computer can connect |
| `server.port` | `9000` | Port to listen on |
| `spring.application.name` | `auth-server` | Name shown in logs |
| `spring.ai.mcp.authorizationserver.dynamic-client-registration.enabled` | `false` | Apps can't register themselves; only the clients listed here exist. The library's default is `true` |
| `spring.security.user.name` / `password` | `user` / `password` | The one person who can log in |

Under `spring.security.oauth2.authorizationserver`:

| Property | Value | Meaning |
|---|---|---|
| `issuer` | `http://127.0.0.1:9000` | This server's identity, written into every token as `iss`. Must match `issuer-uri` in the MCP server exactly |
| `client.claude-code` | | One registered app. `claude-code` here is just a label |
| `...registration.client-id` | `claude-code` | The name the app presents. Must match `--client-id` |
| `...registration.client-authentication-methods` | `none` | A public client: it has no secret, because an app on your machine can't hide one |
| `...registration.authorization-grant-types` | `authorization_code` | The only way to get a token: the browser login that returns a code |
| `...registration.redirect-uris` | `http://localhost:8090/callback` | Where the code may be sent. Must match `--callback-port` |
| `...require-proof-key` | `true` | Logins without PKCE are refused |
| `...token.access-token-time-to-live` | `1h` | How long a token works. There is no refresh token, so you log in again after this |

The signing key is generated at each start, so restarting this server invalidates tokens it issued before.
