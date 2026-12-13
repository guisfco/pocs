# MCP over HTTP and OAuth: questions and answers

Notes taken while building this server. It started as an HTTP copy of the stdio `accountant` server and was later reduced to a hello world.

- [How does authentication work on MCPs?](#how-does-authentication-work-on-mcps)
- [What turns a stdio server into an HTTP one?](#what-turns-a-stdio-server-into-an-http-one)
- [What do `address` and `port` do?](#what-do-address-and-port-do)
- [How would that look for a server hosted outside my machine?](#how-would-that-look-for-a-server-hosted-outside-my-machine)
- [Where is `/mcp` set?](#where-is-mcp-set)
- [How does Claude know the correct path?](#how-does-claude-know-the-correct-path)
- [What does `protocol: STATELESS` mean?](#what-does-protocol-stateless-mean)
- [What is a use case for each protocol?](#what-is-a-use-case-for-each-protocol)
- [What is the difference between `@Tool` and `@McpTool`?](#what-is-the-difference-between-tool-and-mcptool)
- [What is an OAuth authorization server?](#what-is-an-oauth-authorization-server)
- [Is this a pattern? Can the auth server run inside the MCP server?](#is-this-a-pattern-can-the-auth-server-run-inside-the-mcp-server)
- [Would the app then have to handle users and a database?](#would-the-app-then-have-to-handle-users-and-a-database)
- [Does the MCP server need to communicate with the auth server?](#does-the-mcp-server-need-to-communicate-with-the-auth-server)
- [How was authentication added?](#how-was-authentication-added)
- [Is the auth server project complex?](#is-the-auth-server-project-complex)
- [Do I need Keycloak?](#do-i-need-keycloak)
- [How would the setup look with Keycloak?](#how-would-the-setup-look-with-keycloak)
- [Would I have to host the auth server too?](#would-i-have-to-host-the-auth-server-too)
- [What is PKCE?](#what-is-pkce)
- [What is `--callback-port 8090`? What runs on that port?](#what-is---callback-port-8090-what-runs-on-that-port)
- [Why did Claude start a login by itself?](#why-did-claude-start-a-login-by-itself)
- [How can I test everything?](#how-can-i-test-everything)

## How does authentication work on MCPs?

Some MCP servers open a browser window so you can log in. That is a standard **OAuth 2.1 login with PKCE**. The MCP client (Claude Code) gets a token for the MCP server, and your password never passes through Claude.

`hello-world-http` uses this, with [auth-server](../auth-server) as the authorization server.

### Who's who

| Role | What it is | Job |
|---|---|---|
| **MCP client** | Claude Code | Opens the browser, stores the token, sends it |
| **MCP server** | The remote tool server | Checks the token on every request |
| **Authorization server** | Auth0, Keycloak, the product's own login | Shows the login and consent pages, issues tokens |

### The flow

```
Claude Code                      MCP server              Authorization server
    │── 1. request, no token ──────▶│
    │◀─ 401 + "metadata is here" ───│
    │── 2. GET resource metadata ──▶│
    │◀─ "my auth server is X" ──────│
    │── 3. GET auth server metadata ─────────────────────────▶│
    │◀─ authorize URL, token URL ─────────────────────────────│
    │   4. get a client_id
    │   5. open browser ── you log in and click "Allow" ─────▶│
    │◀─ 6. redirect to http://localhost:PORT/callback?code=… ─│
    │── 7. code + PKCE verifier ─────────────────────────────▶│
    │◀─ access token (+ often a refresh token) ───────────────│
    │── 8. Authorization: Bearer <token> ──▶│
```

- **Discovery (1–3):** you only configure the server URL. The 401 response points to `/.well-known/oauth-protected-resource`, which names the authorization server, which publishes its own endpoints.
- **Client ID (4):** the authorization server needs to know which app is asking. It can be pre-registered, or the `client_id` can be an HTTPS URL describing the client (a *Client ID Metadata Document*, now recommended). The older *Dynamic Client Registration* is deprecated, though you'll still see it.
- **The localhost redirect (5–6):** Claude Code briefly listens on a local port, so the browser can hand the code back.
- **PKCE (5 and 7):** the client creates a random secret, sends only its hash in the browser URL, then reveals the secret when exchanging the code. A stolen code is useless without it.
- **Audience:** the client says which server the token is for (`resource=…`). The server must reject tokens issued for anything else, and must not forward your token to another API.

The server doesn't need to build a login page. It publishes the metadata and validates tokens.

In Claude Code, `/mcp` lists your servers and lets you authenticate the ones that need it.

### Cases without this login

- **stdio servers** run as local processes, and the spec says they should take credentials from the environment (for example, an API key in a `.env` file).
- **Access to another service** (your server needs your Google Calendar, say) is a second, separate OAuth flow, and the server keeps that token itself. The spec's way to send you to that login page is called *URL mode elicitation*.

Source: [MCP authorization spec, revision 2026-07-28](https://modelcontextprotocol.io/specification/latest/basic/authorization)

## What turns a stdio server into an HTTP one?

Two changes. The Java code for the tools can stay the same.

**`pom.xml`**:

```diff
- <artifactId>spring-ai-starter-mcp-server</artifactId>
+ <artifactId>spring-ai-starter-mcp-server-webmvc</artifactId>
```

**`application.yaml`**:

```diff
  spring:
    application:
      name: hello-world-http
+   ai:
+     mcp:
+       server:
+         name: hello-world-http
+         protocol: STATELESS
+
+ server:
+   address: 127.0.0.1
+   port: 8081
```

Authentication was added later: see [README.md](README.md).

## What do `address` and `port` do?

```yaml
server:
  # Local proof of concept: only accept connections from this machine
  address: 127.0.0.1
  port: 8081
```

They set where the HTTP server listens.

- **`address: 127.0.0.1`:** only your own computer can connect. Without this line, Spring Boot listens on all network interfaces, so another device on your Wi-Fi could reach the server.
- **`port: 8081`:** the port it listens on. Spring Boot's default is 8080, which other local tools often use.

Together with the endpoint path they give the URL: `http://127.0.0.1:8081/mcp`.

## How would that look for a server hosted outside my machine?

```yaml
server:
  address: 0.0.0.0     # accept connections on all network interfaces
  port: ${PORT:8081}   # use the host's PORT variable, or 8081 if not set
```

If a reverse proxy such as Nginx or Caddy runs **on the same machine** and forwards requests to the app, keep `127.0.0.1`, so only the proxy is exposed.

Changing that line makes the server reachable. To make it safe to host, also:

1. **Use HTTPS:** tokens must not travel in plain text. The hosting platform or reverse proxy usually handles this.
2. **Use real URLs:** set `issuer-uri` to your public authorization server, and allow your real domain in `allowedOrigins` in `SecurityConfig`.
3. **Replace the test login:** `auth-server` has one hardcoded user and password.

Clients then register the public URL:

```bash
claude mcp add --transport http --client-id claude-code --callback-port 8090 \
  hello-world https://mcp.yourdomain.com/mcp
```

## Where is `/mcp` set?

Nowhere in this project: it is Spring AI's default endpoint. To change it, or just make it visible:

```yaml
spring:
  ai:
    mcp:
      server:
        streamable-http:
          mcp-endpoint: /mcp   # this is the default
```

The property is named `streamable-http`, but it applies to `STATELESS` too.

With authentication, `SecurityConfig` also has to know the path, because the token is issued for it. It assumes `/mcp`, so after changing the endpoint add `mcp.resourcePath("/your-path");` there.

## How does Claude know the correct path?

From the URL you register. Claude Code doesn't guess or discover the path: it sends its requests to exactly that address.

```bash
claude mcp add --transport http --scope user hello-world-http http://127.0.0.1:8081/mcp
#                                                            └──── host:port ───┘└path
```

For user scope, the URL is saved in `~/.claude.json`. If the path doesn't match the server's, it gets a 404 and the server shows as failed to connect. After changing the path, register again:

```bash
claude mcp remove hello-world-http --scope user
claude mcp add --transport http --scope user hello-world-http http://127.0.0.1:8081/hello
```

`claude mcp get hello-world-http` shows the saved URL and whether it connects.

## What does `protocol: STATELESS` mean?

The server keeps **no memory of the client between requests**. Each request is handled on its own.

With `STREAMABLE`, the server gives the client a session ID when it connects, the client sends it back in an `Mcp-Session-Id` header, and the server keeps track of that session. With `STATELESS`, there is no session ID.

| | `STATELESS` | `STREAMABLE` |
|---|---|---|
| Session ID | No | Yes |
| Server restarts | Clients just carry on | Sessions are lost, clients must reconnect |
| Several server instances | Any instance can answer | Requests must reach the instance holding the session, or sessions must be shared |
| Server can send messages to the client (progress updates, asking the user a question) | No | Yes |

"Stateless" refers only to the protocol session. The server can still use a database or cache, and authentication still works, because the token is sent with every request.

## What is a use case for each protocol?

Spring AI's `protocol` setting has three values: `STATELESS`, `STREAMABLE` and `SSE`. stdio is included for comparison.

| Option | Use case | Why it fits |
|---|---|---|
| **stdio** | A tool that reads and edits files in a local project, such as the `accountant` server | It runs on your machine for one client, with no port and nothing to host |
| **`STATELESS`** | A currency and payroll API the whole company calls | Every request is independent, so several copies can run behind a load balancer |
| **`STREAMABLE`** | A report generator that takes minutes, shows progress and asks "include bonuses?" midway | The server can send messages back to the client while it works |
| **`SSE`** | Supporting an older client that only speaks SSE | It's the older HTTP transport, deprecated in favor of Streamable HTTP, so don't use it for anything new |

A simple way to choose:

1. **Only you, on your own machine?** Use stdio.
2. **Shared or hosted, with simple request and response tools?** Use `STATELESS`.
3. **The server needs to talk back during a call?** Use `STREAMABLE`.

`hello-world-http` uses `STATELESS` because each call is independent and returns one answer.

## What is the difference between `@Tool` and `@McpTool`?

Both turn a Java method into a tool. `@Tool` is Spring AI's general tool annotation, and `@McpTool` is specific to MCP servers.

| | `@Tool` | `@McpTool` |
|---|---|---|
| Meant for | Any tool an LLM can call, including from your own app with `ChatClient` | Tools served by an MCP server |
| Registration | Needs a `ToolCallbackProvider` bean | Found automatically on Spring beans |
| Parameter annotation | `@ToolParam` | `@McpToolParam` |
| MCP features (title, behavior hints, progress updates) | Not available | Available |

Behavior hints describe what a tool does. `helloWorld` is marked as destructive by default, which can be corrected:

```java
@McpTool(name = "helloWorld", description = "Returns a hello world greeting",
        annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false))
```

## What is an OAuth authorization server?

It is the part that handles logging in. It knows who your users are, checks their passwords and hands out tokens. Think of an office building:

- **Authorization server:** the reception desk. It checks your ID and gives you a visitor badge.
- **MCP server:** a locked room. It doesn't know your password, it only checks that your badge is genuine.
- **Claude Code:** you, carrying the badge.

The badge is the **access token**: text signed by the authorization server, saying who you are, which server it's for and when it expires. **OAuth** is the set of rules for how the three talk to each other.

It's what happens when a website offers "Sign in with Google": Google is the authorization server, and the website never gets your Google password.

## Is this a pattern? Can the auth server run inside the MCP server?

It is the standard OAuth split: the app that protects something is the **resource server** (the MCP server), and the app that handles logins is the **authorization server**.

They can run in the same app. The MCP spec allows either.

| | Same app | Separate apps |
|---|---|---|
| Things to run | One | Two |
| Configuration | Both roles' security rules in one place | Each app has a short, single-purpose setup |
| Learning the flow | Harder to see which part does what | The two roles are visible |
| More MCP servers later | Each would need its own login | They can share one login |

This project keeps them separate.

## Would the app then have to handle users and a database?

If the auth server is in the MCP app, that app handles users and logins. A database isn't required for a proof of concept.

| | Proof of concept | Real use |
|---|---|---|
| **Users** | One user in `application.yaml` | Database, with hashed passwords |
| **Clients** | Defined in `application.yaml` | Database or configuration |
| **Issued logins and tokens** | In memory, lost on restart | Database |
| **Signing key** | Generated at startup | Stored securely and reused |

Separating the apps only moves that work to `auth-server`. To avoid it, use a provider such as Auth0, Okta or a company login.

## Does the MCP server need to communicate with the auth server?

Only a little: it needs the **public key** to check token signatures.

The token is a **JWT**: it carries the user, audience and expiry, signed with the auth server's private key. The MCP server checks it by itself, without calling the auth server on each request. Here it contacts the auth server when the first token arrives and keeps the keys.

- If the auth server goes down, existing tokens keep working until they expire, as long as the MCP server already has the keys.
- If you disable a user, their current token still works until it expires.

The alternative is an **opaque token**, a random string that the MCP server has to ask the auth server about. The `mcp-security` library doesn't support it.

## How was authentication added?

In `hello-world-http`:

- **`pom.xml`:** added `spring-boot-starter-security-oauth2-resource-server` and `org.springaicommunity:mcp-server-security`, and moved Spring Boot from 4.1.2 to 4.2.0, which that library is built for.
- **`application.yaml`:** added `spring.security.oauth2.resourceserver.jwt.issuer-uri`, the auth server it trusts.
- **`SecurityConfig.java`:** requires a token on every request, checks that it was issued for this server, and rejects web pages from other sites.

The tool code did not change. The login itself is handled by [auth-server](../auth-server).

A simpler option, with no browser login, is a fixed API key sent in a header (`claude mcp add ... --header "X-API-Key: <key>"`), which the server compares on each request.

## Is the auth server project complex?

No. It is a `pom.xml`, a main class and an `application.yaml` with one user and one client. Spring provides the login page, the `/oauth2/authorize` and `/oauth2/token` endpoints and token signing, and `mcp-authorization-server` puts the MCP server's URL in the token audience.

What each configuration property does is explained in [auth-server/README.md](../auth-server/README.md#configuration-applicationyaml).

## Do I need Keycloak?

No. The MCP server works with any authorization server; only `issuer-uri` changes.

| Option | Docker | Trade-off |
|---|---|---|
| **Own Spring auth server** (used here) | No | A second small app to run |
| **Keycloak** | Yes | Closer to a production login system, with user management, but more to learn |
| **Hosted provider** (Auth0, Okta, WorkOS, Entra ID) | No | Needs an account and internet, and MCP support varies |

## How would the setup look with Keycloak?

Keycloak replaces `auth-server`. These files have **not been tested**.

`compose.yaml`:

```yaml
services:
  keycloak:
    image: quay.io/keycloak/keycloak:26.7.5
    command: start-dev --import-realm
    ports:
      - "127.0.0.1:8080:8080"
    environment:
      KC_BOOTSTRAP_ADMIN_USERNAME: admin
      KC_BOOTSTRAP_ADMIN_PASSWORD: admin
    volumes:
      - ./realm.json:/opt/keycloak/data/import/realm.json:ro
```

`realm.json`:

```json
{
  "realm": "mcp",
  "enabled": true,
  "users": [{
    "username": "user",
    "enabled": true,
    "email": "user@example.com",
    "emailVerified": true,
    "firstName": "Test",
    "lastName": "User",
    "credentials": [{ "type": "password", "value": "password", "temporary": false }]
  }],
  "clients": [{
    "clientId": "claude-code",
    "publicClient": true,
    "standardFlowEnabled": true,
    "redirectUris": ["http://localhost:8090/callback"],
    "attributes": { "pkce.code.challenge.method": "S256" },
    "protocolMappers": [{
      "name": "mcp-audience",
      "protocol": "openid-connect",
      "protocolMapper": "oidc-audience-mapper",
      "config": {
        "included.custom.audience": "http://127.0.0.1:8081/mcp",
        "access.token.claim": "true"
      }
    }]
  }]
}
```

Then run `docker compose up -d` and set `issuer-uri` to `http://localhost:8080/realms/mcp`.

## Would I have to host the auth server too?

Not for local use. If the MCP server is hosted for others, yes: the auth server must be reachable by the user's browser (login page), Claude Code (tokens) and the MCP server (public keys). That means HTTPS, a database, a persistent signing key and updates.

For something real, a provider is usually the better choice.

## What is PKCE?

**Proof Key for Code Exchange** (pronounced "pixie") makes sure that the app that started a login is the one that finishes it. An app on your machine can't keep a fixed secret hidden, so it makes up a new one for every login.

```
1. Claude Code creates a random string        verifier  (keeps it)
2. It hashes that string                      challenge = SHA-256(verifier)
3. Login starts: sends only the challenge ──▶ auth server remembers it
4. You log in, and a code comes back
5. Exchange: sends code + verifier ─────────▶ auth server hashes the verifier
                                              and compares with the challenge
```

Someone who stole the code doesn't have the verifier, and can't work it out from the challenge.

## What is `--callback-port 8090`? What runs on that port?

Nothing runs there most of the time. It is the port **Claude Code** listens on while you log in, to receive the code. You never start it.

| Port | Who listens | Started by | Running |
|---|---|---|---|
| 9000 | `auth-server`: login page and tokens | You | As long as you leave it |
| 8081 | `hello-world-http`: the tool | You | As long as you leave it |
| 8090 | Claude Code, waiting for the login code | Claude Code | Only during a login |

You log in at `127.0.0.1:9000`, and the browser is then sent to `http://localhost:8090/callback?code=…`.

The port is fixed because the auth server only redirects to registered addresses, so `--callback-port` must match `redirect-uris`. Any free port works.

## Why did Claude start a login by itself?

When a server needs a login, Claude Code gives Claude an `authenticate` tool in place of the server's tools. Asking for something from that server can make Claude call it, which returns the login URL in the chat. It is the same flow as **Authenticate** in `/mcp`.

While that login is waiting, starting another one from `/mcp` can fail, because both need port 8090. Finish the first one, or restart Claude Code, and use only one of the two.

## How can I test everything?

1. Build both projects, then start each in its own terminal (from the folder that contains them):

   ```bash
   /path/to/jdk-27/bin/java -jar auth-server/target/auth-server-0.0.1-SNAPSHOT.jar
   /path/to/jdk-27/bin/java -jar hello-world-http/target/hello-world-http-0.0.1-SNAPSHOT.jar
   ```

2. Check that the server is locked. This returns `401`:

   ```bash
   curl -i -X POST http://127.0.0.1:8081/mcp
   curl http://127.0.0.1:8081/.well-known/oauth-protected-resource/mcp   # names the auth server
   curl http://127.0.0.1:9000/.well-known/oauth-authorization-server     # lists its endpoints
   ```

3. Register and log in as `user` / `password`:

   ```bash
   claude mcp add --transport http --scope user --client-id claude-code --callback-port 8090 \
     hello-world-http http://127.0.0.1:8081/mcp
   claude mcp login hello-world-http
   claude mcp get hello-world-http      # "Connected"
   ```

4. In a new Claude Code session, ask it to call the `helloWorld` tool. It returns `Hello, world!`.

The token lasts 1 hour, and restarting `auth-server` invalidates it. In either case, log in again.
