# Ratchet UI

## What is Ratchet UI?

Ratchet UI is a web application for managing [Ratchet Relay Server](https://github.com/ratchet-relay/ratchet-server)
clusters, run by a team as a shared service. People sign in to the UI, and every call it makes to a
cluster runs as that person: with their own client certificate, under the cluster's own ACL rules.
There is no shared admin identity behind the UI.

- **Each user acts as themselves** - a user uploads their client certificate and key once per
  cluster. The key is stored encrypted and can be opened only by that user at sign-in, with a
  passkey (WebAuthn PRF) or a passphrase. The server's ACL rules decide what each user may do, and
  the UI shows what their rules allow.
- **Cluster management** - topics, ACL rules, groups and their leaders, nodes (add, promote,
  remove, health), publishing a message, and committing or rolling back a prepared transaction.
- **Sign-in** - local accounts, OpenID Connect, GitHub and passkeys. New users join at once or
  after a UI admin approves them, optionally only from allowed e-mail domains.
- **Audit log** - every change, with who made it and the result.
- **Guided setup** - a first-run wizard, opened with a one-time token from the server log.

Status: pre-release. The backend and its REST API (`/api`) are built and tested against a real
server. The UI has its setup, sign-in, administration and cluster screens: clusters with uploaded
or issued certificates, and each cluster's overview (its health, what needs attention, who leads
and where the data is), nodes, groups, settings, topics (create, change and drop) and ACL records.
Still to come in the UI: publishing a message, changing ACL records, adding, promoting and removing
nodes, moving a group's leader, and transactions.

## Requirements

| Need | Version |
|------|---------|
| Java | 25 |
| PostgreSQL | 14 or newer |
| Ratchet Relay Server | the clusters to manage |

Node.js is not needed: the build downloads its own. Building with the tests needs Docker.

## Build

```sh
./mvnw verify
```

This builds the frontend and the backend, checks the format and Checkstyle rules, and runs the
tests, then the browser tests ([Browser tests](#browser-tests); `-DskipE2e` leaves them out). The
tests need Docker: they run PostgreSQL 14, the oldest version the UI supports, through
Testcontainers ([Docker](#docker)). The integration tests (`*IT`) run against a built server, found
through `-Dratchet.server` (default: `../ratchet-server`); without one they are skipped with a
message.

`-DskipTests` skips only the unit tests: Failsafe (3.6 and later) ignores it, so the integration
tests still run. `-DskipITs` skips the integration tests and the browser tests, `-DskipE2e` only the
browser tests. A quick build with no tests at all:

```sh
./mvnw verify -DskipTests -DskipITs
```

The application is `ratchet-ui-backend/target/ratchet-ui-backend-<version>.jar`.

### Docker

The tests start their PostgreSQL in Docker through Testcontainers, one container per test JVM, and
remove it at the end. `-Dratchet.ui.test.postgres.image=postgres:18-alpine` runs them on another
version. With Colima, tell Testcontainers where Docker is, in the shell or in
`~/.testcontainers.properties` (`docker.host=...`):

```sh
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

The REST API is described by an OpenAPI document, committed as `ratchet-ui-frontend/openapi.json`
(the frontend builds its API types from it). A change to the API fails the build until that copy is
rewritten:

```sh
./mvnw -pl ratchet-ui-backend -am test -Dtest=OpenApiDocumentTest -Dsurefire.failIfNoSpecifiedTests=false -Dopenapi.write=true
```

### Frontend

The single-page app is in `ratchet-ui-frontend` (React and TypeScript, built with Vite). The Maven
build does all of it with a Node of its own: the API types generated from `openapi.json`, `tsc` and
the Vite build, the unit tests (Vitest; `-DskipTests` skips them) and, in `verify`, ESLint and
Prettier, which fail the build as Checkstyle and Spotless do.

To work on it with live reload, start the backend (see [Run](#run)) on plain HTTP: a config file
with `port: 8080`, `public-url: http://localhost:5173` and no `tls` entries, and
`RATCHET_UI_PLAIN_HTTP=true`. Then Vite:

```sh
cd ratchet-ui-frontend
npm ci
npm run dev
```

The app is on `http://localhost:5173`; Vite forwards `/api` and the OAuth paths to the backend. Use
`http://localhost:5173` as the public URL of a development install, so sign-in redirects and
passkeys match. `npm` needs Node 26 (`.nvmrc`), or use the build's own after a Maven build:
`export PATH="$PWD/target/node:$PATH"`.

| Command | What it does |
|---------|--------------|
| `npm run dev` | generates the API types, then serves the app with live reload |
| `npm test` | the unit tests |
| `npm run lint` | ESLint and `prettier --check` |
| `npm run format` | formats with Prettier, then applies ESLint's fixes |
| `npm run generate` | the API types from `openapi.json` (`src/api/schema.gen.d.ts`, not committed) |

### Browser tests

`ratchet-ui-e2e` drives the packaged application in Chromium with Playwright. Each test class
starts the jar as an operator would (`java -jar`, its own database and master key, free ports) and
reads the setup token from its log. Their PostgreSQL is the tests' own ([Docker](#docker)). On the
first run Playwright downloads Chromium into its cache.

Run only the browser tests (the rest of the build is still made, without its tests):

```sh
./mvnw verify -pl ratchet-ui-e2e -am -DskipTests -DskipITs -DskipE2e=false
```

Add `-De2e.headed=true` to watch the browser. A failed test leaves its trace and a screenshot in
`ratchet-ui-e2e/target/e2e-traces/<class>/`; open the trace with
`npx playwright show-trace <file>.zip` or at [trace.playwright.dev](https://trace.playwright.dev).
The application's output is in `ratchet-ui-e2e/target/e2e-logs/<class>.log`.

## Run

```sh
cp ratchet-ui.example.yml /etc/ratchet-ui/ratchet-ui.yml    # then fill in the public URL
export SPRING_CONFIG_ADDITIONAL_LOCATION=file:/etc/ratchet-ui/ratchet-ui.yml
java -jar ratchet-ui-backend/target/ratchet-ui-backend-*.jar
```

The UI needs its config file, `ratchet-ui.yml`, made from the template
[`ratchet-ui.example.yml`](ratchet-ui.example.yml) and named by Spring's
`SPRING_CONFIG_ADDITIONAL_LOCATION`. It gives the public URL, the port, and the **names** of the
environment variables holding the secrets: each secret entry is a placeholder `${NAME}`, never a
value. Set those variables where the UI runs before it starts (a process sees only the environment
it started with).

| What | Holds | Default name |
| --- | --- | --- |
| TLS certificate | the certificate in PEM, its chain after it, or `file:/absolute/path` | `RATCHET_UI_TLS_CERTIFICATE` |
| TLS key | its unencrypted key in PEM, or `file:/absolute/path` | `RATCHET_UI_TLS_KEY` |
| Database URL | `jdbc:postgresql://host:5432/ratchet_ui` (PostgreSQL 14 or later) | `RATCHET_UI_DB_URL` |
| Database user | a user that can create tables (the UI migrates its schema) | `RATCHET_UI_DB_USERNAME` |
| Database password | the password, or `file:/absolute/path` | `RATCHET_UI_DB_PASSWORD` |
| Master key | base64 of 32 random bytes (`openssl rand -base64 32`), or `file:/absolute/path` | `RATCHET_UI_MASTER_KEY` |

To use other names, rename the placeholders in the file. On the first start, the log prints a setup
token (`ratchet_...`). Open the UI and give it the token to start the setup wizard, which shows what
the file and the environment give it and binds the master key.

- **The master key encrypts every secret the UI stores. If it is lost, the installation is lost:
  nothing can recover it.** Keep a copy outside the server. Setup binds the key to the
  installation.
- A secret given as `file:/absolute/path` is checked at every start: others may have no permission
  and the group may not write (`chmod 0400`, or `0440` for a group). For a Kubernetes secret volume,
  use `defaultMode: 0440` with the pod's `fsGroup`, or `0400` only if the pod runs as root.
- Several instances can run from the first start: the first one makes the setup token, stores it in
  the database, and every instance prints that same token, so any instance's log has it. A restart
  keeps it; it stops working when setup finishes. Sessions, the setup session among them, live in
  each instance's memory: behind a load balancer, keep each user on one instance (sticky sessions)
  from the first start.

### Configuration

The UI serves **HTTPS only**, on port 8443 by default (`server.port` in the file), with the
certificate the file names. The public URL must start with `https://`; behind a proxy, it is the
proxy's address. A self-signed certificate, or one from a private CA, is served with a warning in
the log and in the wizard: browsers trust it only where told to, and passkeys need that trust.

The start stops, and the log says why, when the file is missing, an entry is missing or holds a
value instead of a placeholder, a variable it names is not set, the public URL is not `https://`,
or the certificate cannot be served (not PEM, or the key does not match). On Kubernetes, put the
file in a ConfigMap and the secrets in a Secret.

**Local accounts need mail** (password resets and address confirmation go by mail). While they are
on, mail cannot be turned off, in the wizard or by an admin, and local accounts cannot be turned on
while mail is off. Each local account gives an e-mail address. With only OIDC or GitHub sign-in,
mail is optional. Settings that break this rule, from properties or stored (for example
`ratchet.ui.login.local=true` with `ratchet.ui.smtp.enabled=false`), stop the start, and the log
says why; so does requiring local accounts to confirm their address with mail off.

A database or master key that cannot be used once started does not stop the UI: it serves only
`GET /api/setup`, which says why (`blocked`), its log says more, and its readiness probe is out of
service, so a rolling deploy stops at the bad instance. A database that cannot be reached is tried
again every 10 seconds (`ratchet.ui.db.retry`), so an instance that starts before PostgreSQL
recovers by itself.

Other settings take the usual Spring Boot ways, with no rebuild: the file, environment variables
(`RATCHET_UI_SMTP_HOST` for `ratchet.ui.smtp.host`) and command-line flags. They are documented in
`ratchet-ui-backend/src/main/resources/application.properties`.

The actuator (health, metrics) is on 8081, plain HTTP: keep it on a private network. Kubernetes
probes: `/actuator/health/liveness` and `/actuator/health/readiness` on 8081.

`RATCHET_UI_PLAIN_HTTP=true` serves plain HTTP, allows an `http://` public URL and needs no `tls`
entries. It is meant for the local image, development and tests. Anywhere else, use it only behind
a proxy that ends HTTPS, with the proxy's `https://` address as the public URL: browsers allow
passkeys only over HTTPS (or on localhost), and session cookies are marked `Secure` only with an
`https://` public URL. Every start logs a warning while it is set.

For development, `RATCHET_UI_API_DOCS_ENABLED=true` serves the OpenAPI document at `/v3/api-docs`
and Swagger UI at `/swagger-ui.html`. Leave it off in production: the document maps every route.

### Recovery

If nobody can sign in any more (a login provider's secret rotated, a provider gone, a domain list
that shuts everyone out, no admin left to approve registrations), recovery opens the sign-in
settings again. It needs access to the server's environment and log; it grants nothing a
certificate does not: becoming a UI admin still takes a certificate with `admin` on `*`.

1. Run one instance only, and restart it with `RATCHET_UI_RECOVERY_ENABLED=true`. Recovery runs on
   that instance alone; others started without the switch serve as usual.
2. The log prints a recovery token. While recovery runs, the UI serves only its recovery page;
   everything else answers 503.
3. Open the UI and give it the token. The recovery page shows the UI admins, the login methods,
   the registration settings and the users waiting or disabled, and lets you fix them: login
   methods, allowed domains, settings, approving registrations, enabling and disabling users.
   Every change is in the audit log, under the recovery run.
4. If you need an account, sign in from the same browser by any enabled method, or register a
   local account there. That account becomes the recovery account: made if new (whatever the
   registration mode; allowed domains still apply), made active if it was waiting or disabled. One
   account per recovery; nobody else signs in while recovery runs. While the first cluster waits,
   it also becomes the first account, the one that adds the first cluster.
5. The recovery account may set its passphrase or passkey and upload (or enroll) a certificate
   holding `admin` on `*` on a cluster, which proves it a UI admin. Nothing else is open to it
   until recovery finishes.
6. Finish recovery: the UI serves normally at once, with no restart; the recovery account stays
   signed in. You may clear the other admins as you finish (the default comes from the setting
   set in the wizard): every other user's stored certificate with `admin` on `*` (uploaded keys
   and D enrollments) is deleted and their sessions end. Clearing needs the recovery account to
   hold a current proof of admin, so the UI is never left without an admin. It does not touch the
   clusters' rules: revoke a lost certificate's `admin` on `*` on the cluster too.
7. Remove `RATCHET_UI_RECOVERY_ENABLED` before the next start, or that start begins another
   recovery (with a new token).

Every other UI admin sees a banner about the recovery (when, which account, whether it cleared)
until they dismiss it, also for a recovery that a restart ended before it finished.

Until the recovery page is built, use the API: `POST /api/recovery/session` with
`{"token": "..."}`, `GET /api/recovery`, the `/api/admin/*` routes, the sign-in routes under
`/api/auth`, and `POST /api/recovery/finish` with `{"clearAdmins": true}` or `false`; the banner
is in `GET /api/banners` (kind `recoveryRun`), dismissed by `POST
/api/banners/recovery/{runId}/dismiss`.

The switch is ignored, with a warning, while setup is not finished: the setup token serves then.

## Run with Docker

Two images are built from the one `Dockerfile`, and published with each release to
`ghcr.io/ratchet-relay/ratchet-ui` (none is published yet):

| Image | Tag | For |
|-------|-----|-----|
| local | `X.Y.Z-local`, `local` | trying the UI on your own machine: PostgreSQL, a test mail server and the UI in one container, nothing else to install |
| server | `X.Y.Z`, `latest` | production: the UI alone, the database and the master key from your platform |

### Local

```sh
docker run -d --name ratchet-ui -p 8080:8080 -p 8025:8025 -v ratchet-ui:/var/lib/ratchet-ui \
  ghcr.io/ratchet-relay/ratchet-ui:local
docker logs ratchet-ui    # the setup token
```

Open <http://localhost:8080> and give it the setup token. The first start makes a PostgreSQL
database, its password and a master key in the volume `ratchet-ui`; later starts reuse them, so
keep the volume: removing it removes the installation. `docker stop` stops the UI, then PostgreSQL.

**For local use only:** the master key is kept in the same volume as the database it protects.

Local accounts need mail (password resets, address confirmation), so the image includes a test
mail server, [Mailpit](https://github.com/axllent/mailpit). In the setup's Email step, use host
`127.0.0.1`, port `1025`, security none, and no user name or password; the test code, and every
mail the UI sends later, arrive in its inbox at <http://localhost:8025>. It keeps mail in memory
only, and sends nothing on.

This image alone serves plain HTTP, on 8080, and writes its own config file. Its public URL is
`http://localhost:8080`. To use another address or port, set it with `-e
RATCHET_UI_PUBLIC_URL=...`: passkeys are bound to it.

A Ratchet Relay server running on your machine, outside Docker, is not at `127.0.0.1` from inside
the container. When you add the cluster, map each node address the server reports (such as
`127.0.0.1:<port>`) to `host.docker.internal:<port>`, in the cluster's address map. On
Linux, start the container with `--add-host=host.docker.internal:host-gateway` too.

### Server

```sh
docker run -d -p 8443:8443 \
  -v /path/to/ratchet-ui.yml:/etc/ratchet-ui/ratchet-ui.yml:ro \
  -e SPRING_CONFIG_ADDITIONAL_LOCATION=file:/etc/ratchet-ui/ratchet-ui.yml \
  -e RATCHET_UI_TLS_CERTIFICATE=file:/run/secrets/tls.crt \
  -e RATCHET_UI_TLS_KEY=file:/run/secrets/tls.key \
  -e RATCHET_UI_DB_URL=jdbc:postgresql://db.example.com:5432/ratchet_ui \
  -e RATCHET_UI_DB_USERNAME=ratchet_ui \
  -e RATCHET_UI_DB_PASSWORD=file:/run/secrets/db-password \
  -e RATCHET_UI_MASTER_KEY=file:/run/secrets/master-key \
  -v /path/to/secrets:/run/secrets:ro \
  ghcr.io/ratchet-relay/ratchet-ui:latest
```

The config file and the variables of [Run](#run), injected by your platform (a Kubernetes
ConfigMap and Secret, a secret store's agent). The template is in the image too, at
`/opt/ratchet-ui/ratchet-ui.example.yml`. It runs as user `ratchet` (uid 10001): secret files must
be readable by it.

### Issuer keys on an HSM (optional)

For clusters where the UI issues short-lived certificates (mode `issued`), the UI holds an
intermediate CA key that can sign any client identity in the cluster's trust domain. By default it
is kept in the database, sealed with the master key. To keep it on an HSM, or a KMS that ships a
PKCS#11 library, instead:

```sh
-e RATCHET_UI_ISSUER_PKCS11_LIBRARY=/opt/pkcs11/libvendor.so \
-e RATCHET_UI_ISSUER_PKCS11_SLOT=<slot id> \
-e RATCHET_UI_ISSUER_PKCS11_PIN=file:/run/secrets/hsm-pin \
-v /path/to/vendor/lib:/opt/pkcs11:ro
```

The image does not ship any vendor's library: mount it, or build an image `FROM` this one that adds
it. It must run on Ubuntu 24.04 (glibc). Then choose `"keyStore": "pkcs11"` when adding a cluster,
or in a rekey to move an existing cluster's key onto the token. The key is made on the token and
never leaves it. Keys the UI stops using stay on the token: the audit log names each one for you to
delete.

### Build the images yourself

```sh
./mvnw package -DskipTests
docker build --target local -t ratchet-ui:local .
docker build --target server -t ratchet-ui:server .
```

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Contributors sign the Contributor License Agreement
([CLA.md](CLA.md)) once, through the check on their first pull request.

## License

Ratchet UI is licensed under the GNU Affero General Public License, version 3 only
([LICENSE](LICENSE)). "Ratchet Relay" is a trademark of Will Fitch ([TRADEMARKS.md](TRADEMARKS.md)).
