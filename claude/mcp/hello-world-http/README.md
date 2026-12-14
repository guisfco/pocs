# hello-world-http

A minimal [Model Context Protocol](https://modelcontextprotocol.io) server over **Streamable HTTP** (Spring Boot + Spring AI).

Endpoint: `http://127.0.0.1:8081/mcp`. Every request needs either an OAuth token issued by [auth-server](../auth-server) or an API key.

## Tools

| Tool | Parameters | Returns |
|---|---|---|
| `helloWorld` | none | `Hello, world!` |

## Requirements

- Java 27 (see `java.version` in `pom.xml`)

## Build and run

```bash
JAVA_HOME=/path/to/jdk-27 ./mvnw clean package
/path/to/jdk-27/bin/java -jar target/hello-world-http-0.0.1-SNAPSHOT.jar
```

Unlike a stdio server, you start it yourself. To use the browser login, [auth-server](../auth-server) has to be running too.

## Register in Claude Code (user scope)

Use one of the two methods.

**Browser login (OAuth):**

```bash
claude mcp add --transport http --scope user --client-id claude-code --callback-port 8090 \
  hello-world-http http://127.0.0.1:8081/mcp
```

Then run `/mcp` in Claude Code, pick the server, authenticate and log in as `user` / `password`.

**API key**, which needs no `auth-server`. Each client has its own key. The header value is the key ID, a dot, then that key's secret:

| Key ID | Entry in `application.yaml` with its secret |
|---|---|
| `ci-pipeline` | `mcp.api-keys.ci-pipeline-client` |
| `invoice-agent` | `mcp.api-keys.invoice-agent-client` |

The secrets there are test values for local use and must not contain dots.

```bash
claude mcp add --transport http --scope user hello-world-http http://127.0.0.1:8081/mcp \
  --header "X-API-key: ci-pipeline.secret123"
```

To add or revoke a key, change `application.yaml` and `SecurityConfig`, then restart. Keys are not split further by permission: every one can call every tool.

Remove it with:

```bash
claude mcp remove hello-world-http --scope user
```

## Security

Every request needs a token or an API key. For a token, `SecurityConfig` checks its signature, issuer, expiry and audience. Browser requests from non-local origins are rejected either way.

| Setting | Meaning |
|---|---|
| `spring.security.oauth2.resourceserver.jwt.issuer-uri` | The authorization server whose tokens are accepted |
| `validateAudienceClaim(true)` | The token must have been issued for this server |
| `allowedOrigins(...)` | Web pages from other sites can't call the server |
| `mcp.api-keys.*` | Secret of each API key. Keys never expire and identify a client, not a person |

This is a local proof of concept: it uses plain HTTP.

## Notes

See [QUESTIONS.md](QUESTIONS.md) for how authentication, the settings and the protocol options work.
