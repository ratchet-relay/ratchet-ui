# Contributing

Contributions are welcome through pull requests to `main`. Nobody pushes to `main` directly.

## Contributor License Agreement

Before a pull request can be merged, its author signs the Contributor License Agreement
(`CLA.md`). The CLA check comments on your first pull request with a link; you sign by logging in
with GitHub, once, and the check passes. The agreement lets the project keep its license choices
open, for example to offer Ratchet UI under another license later. You keep the copyright in your
work.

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
