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

Node.js is not needed: the build downloads its own.

## Build

```sh
./mvnw verify
```

This builds the frontend and the backend, checks the format and Checkstyle rules, and runs the
tests on an embedded PostgreSQL (no Docker needed). The integration tests (`*IT`) run against a
built server, found through `-Dratchet.server` (default: `../ratchet-server`); without one they are
skipped with a message.

The application is `ratchet-ui-backend/target/ratchet-ui-backend-<version>.jar`.

## Run

The database and the master key come from the environment and are required: without them the UI
does not start.

```sh
export RATCHET_UI_DB_URL=jdbc:postgresql://localhost:5432/ratchet_ui
export RATCHET_UI_DB_USERNAME=ratchet_ui
export RATCHET_UI_DB_PASSWORD=...                       # or file:/absolute/path
export RATCHET_UI_MASTER_KEY="$(openssl rand -base64 32)" # or file:/absolute/path
java -jar ratchet-ui-backend/target/ratchet-ui-backend-*.jar
```

- The database user must be able to create tables: the UI migrates its schema at start.
- **The master key encrypts every secret the UI stores. If it is lost, the installation is lost:
  nothing can recover it.** Keep a copy outside the server. Setup binds the key to the
  installation, and a different key stops later starts.
- A secret given as `file:/absolute/path` is checked at every start: others may have no permission
  and the group may not write (`chmod 0400`, or `0440` for a group). For a Kubernetes secret volume,
  use `defaultMode: 0440` with the pod's `fsGroup`, or `0400` only if the pod runs as root.

The UI listens on port 8080 and the actuator (health, metrics) on 8081; keep 8081 on a private
network. On the first start, the log prints a setup token. Open the UI and give it the token to
start the setup wizard.

Other settings are Spring Boot properties under `ratchet.ui.*`, documented in
`ratchet-ui-backend/src/main/resources/application.properties`.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Contributors sign the Contributor License Agreement
([CLA.md](CLA.md)) once, through the check on their first pull request.

## License

Ratchet UI is licensed under the GNU Affero General Public License, version 3 only
([LICENSE](LICENSE)). "Ratchet Relay" is a trademark of Will Fitch ([TRADEMARKS.md](TRADEMARKS.md)).
