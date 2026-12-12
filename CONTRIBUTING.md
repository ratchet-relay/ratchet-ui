# Contributing

Contributions are welcome through pull requests to `main`. Nobody pushes to `main` directly.

## Contributor License Agreement

Before a pull request can be merged, its author signs the Contributor License Agreement
(`CLA.md`). The CLA check comments on your first pull request with a link; you sign by logging in
with GitHub, once, and the check passes. The agreement lets the project keep its license choices
open, for example to offer Ratchet UI under another license later. You keep the copyright in your
work.

## Issues

Report a bug, an accessibility barrier or a feature request through the issue forms. Report a
security problem privately, through
[the security report form](https://github.com/ratchet-relay/ratchet-ui/security/advisories/new),
never in a public issue.

## Checks

Every push to a pull request runs the format checks, Checkstyle and the tests, with the
integration tests against a server built from the commit in `.github/ratchet-server.ref`. A change
only to the frontend runs the frontend's checks and tests alone. A new push cancels the run still
in progress. When you merge, the merge queue also runs the browser tests before `main` moves; a
failure there is reported on the pull request. A change that touches no code (docs, Docker files,
workflows) skips the builds and tests: the checks still report and pass.

## Before you open a pull request

- Discuss a new REST endpoint, table, public interface or module, or a larger design change, in
  an issue first.
- Follow the code rules in `CLAUDE.md` ("Code rules"). `./mvnw spotless:apply` fixes the format;
  the blank-line rules are checked by Checkstyle and are not fixed for you.
- Build with Java 25 and Docker: `./mvnw verify`. It checks the format, runs Checkstyle and runs
  the tests, with PostgreSQL through Testcontainers (README, "Docker"), and the browser tests
  (`-DskipE2e` leaves those out). The integration tests (`*IT`) run against a real
  server: they find it through `-Dratchet.server` (default: `../ratchet-server`) and are skipped,
  with a message, when it is not built.
- Add tests for what you change.
- Keep a pull request to one change.

## License

Ratchet UI is licensed under the GNU Affero General Public License, version 3 only (`LICENSE`).
By contributing you agree that your contribution is licensed under it, and under the CLA.
