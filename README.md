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
server. The screens are not: the page served today only shows the setup state. The UI issuing
short-lived certificates itself, as an intermediate CA of the cluster, is designed and comes next.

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

To work on it with live reload, start the backend (see [Run](#run)) on port 8080, then Vite:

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
java -jar ratchet-ui-backend/target/ratchet-ui-backend-*.jar
```

The UI starts with nothing configured. On the first start, the log prints a setup token
(`ratchet_...`). Open the UI and give it the token to start the setup wizard. The wizard never
takes a secret: it asks for the **names** of the environment variables that hold the TLS
certificate, the database and the master key (any names your organization uses), checks what they
hold, and writes the names to a config file. So set those variables where the UI runs **before** it starts: a process sees only the
environment it started with, and a variable added later needs a restart.

| What | Holds | Default name |
| --- | --- | --- |
| TLS certificate | the server certificate then its chain, PEM, or `file:/absolute/path` | `RATCHET_UI_TLS_CERTIFICATE` |
| TLS key | its private key, PEM (unencrypted), or `file:/absolute/path` | `RATCHET_UI_TLS_KEY` |
| Database URL | `jdbc:postgresql://host:5432/ratchet_ui` (PostgreSQL 14 or later) | `RATCHET_UI_DB_URL` |
| Database user | a user that can create tables (the UI migrates its schema) | `RATCHET_UI_DB_USERNAME` |
| Database password | the password, or `file:/absolute/path` | `RATCHET_UI_DB_PASSWORD` |
| Master key | base64 of 32 random bytes (`openssl rand -base64 32`), or `file:/absolute/path` | `RATCHET_UI_MASTER_KEY` |

Variables set under the default names need no config file: the wizard shows those steps preset.

Until HTTPS is settled, the UI serves plain HTTP and answers only the token and the TLS step (the
setup token crosses plain HTTP once). The TLS step either serves HTTPS from the certificate and key
it is given, switching the running UI to HTTPS on the same port (or another) without a restart, or
records that HTTPS ends before the UI (a proxy or load balancer). The switch ends every session
and prints a new setup token: give it again over HTTPS. The wizard then goes to the same address
over `https`, so a port mapped by Docker or a Kubernetes Service keeps working; a new port works
only where it is published (a container publishes only the ports it maps). `RATCHET_UI_TLS_ENABLED=false` settles it
in advance (behind a proxy that ends TLS); the certificate under the default names settles it the
other way. The actuator's port always serves plain HTTP.

- **The master key encrypts every secret the UI stores. If it is lost, the installation is lost:
  nothing can recover it.** Keep a copy outside the server. Setup binds the key to the
  installation.
- A secret given as `file:/absolute/path` is checked at every start: others may have no permission
  and the group may not write (`chmod 0400`, or `0440` for a group). For a Kubernetes secret volume,
  use `defaultMode: 0440` with the pod's `fsGroup`, or `0400` only if the pod runs as root.
- Run **one** instance until setup is finished: each instance prints its own token and keeps its
  setup session in memory. Sessions stay in memory after setup too: behind a load balancer, keep
  each user on one instance (sticky sessions).

### Configuration

The jar takes settings the usual Spring Boot ways, with no rebuild: environment variables
(`RATCHET_UI_PUBLIC_URL` for `ratchet.ui.public-url`), command-line flags
(`--ratchet.ui.public-url=...`), and files. Other settings are documented in
`ratchet-ui-backend/src/main/resources/application.properties`.

The wizard's config file is `ratchet-ui.yml`, in the jar's folder by default. It holds only
variable names, as placeholders with empty defaults:

```yaml
ratchet:
  ui:
    tls:
      certificate: "${CORP_TLS_CERT:}"
      key: "${CORP_TLS_KEY:}"
      enabled: true
    db:
      url: "${ASBASDFASD:}"
      username: "${QWERTYQWE:}"
      password: "${ZXCVZXCVZ:}"
    master-key: "${MK_7731:}"
server:
  port: 8443
```

Beside the names, two plain settings: whether the UI serves HTTPS itself (`enabled`), and the port
when the TLS step changed it. A port set by `SERVER_PORT` or a flag wins, and the TLS step keeps it.

To keep it elsewhere, set Spring's own `SPRING_CONFIG_ADDITIONAL_LOCATION` to a folder
(`/etc/ratchet-ui/`): the UI reads and writes the file there. When the folder cannot be written (a
read-only container), the wizard shows the file to copy or download. On Kubernetes, put it in a
ConfigMap mounted at that folder; no persistent volume is needed. Setup cannot finish until the
file there holds what the wizard took (it reads the file again to check), since the next start
would forget it.

A TLS certificate, database or master key in force that cannot be used does not stop the UI: it
serves only `GET /api/setup` (over plain HTTP when the certificate is the problem), which says why
(`blocked`), its log says more, and its readiness probe is out of
service, so a rolling deploy stops at the bad instance. A database that cannot be reached is tried
again every 10 seconds (`ratchet.ui.db.retry`), so an instance that starts before PostgreSQL
recovers by itself. Database variables that hold nothing block too (`databaseNotSet`) when the
config file names them or when some of the URL, user and password are set: a secret that failed to
load is not taken for a first install. With the default names and no config file, losing all three
looks like a first install: the UI opens the wizard and reports ready. The TLS variables work the
same way (`tlsNotSet`, `tlsInvalid`). An expired certificate is still served, with a warning in the
log: renew it.

The UI listens on port 8080 and the actuator (health, metrics) on 8081; keep 8081 on a private
network. Kubernetes probes: `/actuator/health/liveness` and `/actuator/health/readiness` on 8081.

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
   account per recovery; nobody else signs in while recovery runs. While the cluster step waits,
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
| local | `X.Y.Z-local`, `local` | trying the UI on your own machine: PostgreSQL and the UI in one container, nothing else to install |
| server | `X.Y.Z`, `latest` | production: the UI alone, the database and the master key from your platform |

### Local

```sh
docker run -d --name ratchet-ui -p 8080:8080 -v ratchet-ui:/var/lib/ratchet-ui \
  ghcr.io/ratchet-relay/ratchet-ui:local
docker logs ratchet-ui    # the setup token
```

Open <http://localhost:8080> and give it the setup token. The first start makes a PostgreSQL
database, its password and a master key in the volume `ratchet-ui`; later starts reuse them, so
keep the volume: removing it removes the installation. `docker stop` stops the UI, then PostgreSQL.

**For local use only:** the master key is kept in the same volume as the database it protects.

The public URL is preset to `http://localhost:8080`, and the image serves plain HTTP
(`RATCHET_UI_TLS_ENABLED=false`): the TLS step is preset. To use another address or port, set it at
the first start with `-e RATCHET_UI_PUBLIC_URL=...`: passkeys are bound to it.

A Ratchet Relay server running on your machine, outside Docker, is not at `127.0.0.1` from inside
the container. When you add the cluster, map each node address the server reports (such as
`127.0.0.1:<port>`) to `host.docker.internal:<port>`, in the cluster's address map. On
Linux, start the container with `--add-host=host.docker.internal:host-gateway` too.

### Server

```sh
docker run -d -p 8080:8080 \
  -e RATCHET_UI_TLS_CERTIFICATE=file:/run/secrets/tls.crt \
  -e RATCHET_UI_TLS_KEY=file:/run/secrets/tls.key \
  -e RATCHET_UI_DB_URL=jdbc:postgresql://db.example.com:5432/ratchet_ui \
  -e RATCHET_UI_DB_USERNAME=ratchet_ui \
  -e RATCHET_UI_DB_PASSWORD=file:/run/secrets/db-password \
  -e RATCHET_UI_MASTER_KEY=file:/run/secrets/master-key \
  -v /path/to/secrets:/run/secrets:ro \
  ghcr.io/ratchet-relay/ratchet-ui:latest
```

The same variables as [Run](#run), injected by your platform (a Kubernetes secret, a secret
store's agent), under the default names as here, or under your own names given to the wizard
([Configuration](#configuration)). It runs as user `ratchet` (uid 10001): secret files must be
readable by it. Behind a proxy that ends TLS, give `-e RATCHET_UI_TLS_ENABLED=false` instead of
the certificate and key.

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
