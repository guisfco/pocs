# hello-world-http

A minimal [Model Context Protocol](https://modelcontextprotocol.io) server over **Streamable HTTP** (Spring Boot + Spring AI).

Endpoint: `http://127.0.0.1:8081/mcp`. It requires an OAuth token issued by [auth-server](../auth-server).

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

Unlike a stdio server, you start it yourself. Both this server and [auth-server](../auth-server) have to be running for you to log in.

## Register in Claude Code (user scope)

```bash
claude mcp add --transport http --scope user --client-id claude-code --callback-port 8090 \
  hello-world-http http://127.0.0.1:8081/mcp
```

Then run `/mcp` in Claude Code, pick the server, authenticate and log in as `user` / `password`.

Remove it with:

```bash
claude mcp remove hello-world-http --scope user
```

## Security

Every request needs a token. `SecurityConfig` checks its signature, issuer, expiry and audience, and rejects browser requests from non-local origins.

| Setting | Meaning |
|---|---|
| `spring.security.oauth2.resourceserver.jwt.issuer-uri` | The authorization server whose tokens are accepted |
| `validateAudienceClaim(true)` | The token must have been issued for this server |
| `allowedOrigins(...)` | Web pages from other sites can't call the server |

This is a local proof of concept: it uses plain HTTP.

## Notes

See [QUESTIONS.md](QUESTIONS.md) for how authentication, the settings and the protocol options work.
