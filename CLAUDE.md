# Ratchet UI

A web UI to manage Ratchet Server (`~/projects/ratchet-relay/ratchet-server`), used by teams as a shared service. Design notes and the state of the work are outside this repo, in `~/projects/claude-files/ratchet-ui/`: `context.md` (START HERE), `backend.md` (the backend design), and one file per phase (`u1.md`, ...).

## Layout

A Maven multi-module build. The root `pom.xml` is `ratchet-ui-parent` (plugin versions, Java release, shared rules). Modules, in build order:

- `ratchet-ui-build/`: the project's own Checkstyle checks and their configuration (`checks.xml`), used by the backend's build; never deployed. A build of one module needs `-am` (for example `-pl ratchet-ui-backend -am`), or the checks come from the local Maven repository: missing on a fresh machine, out of date after a check changes.
- `ratchet-ui-frontend/`: the single-page app, built with Vite and npm through the Maven build; packaged as a jar holding the built files under `META-INF/resources/`.
- `ratchet-ui-backend/`: the Spring Boot application (package `com.ratchetrelay.ui`). Depends on the frontend jar, so the one boot jar serves the app.
- `ratchet-ui-e2e/`: browser tests against the packaged jar; never deployed. Playwright (Chromium), PostgreSQL through Testcontainers (needs Docker; README "Browser tests"). Tests in `com.ratchetrelay.ui.e2e`, named `*IT`; page objects in `.page`, locators by role and label; the harness in `.support` (`RunningApp`, `Chromium`, `VirtualAuthenticator`, `AppApi`; PostgreSQL through the backend's `TestPostgres`). Helpers shared with the backend's tests come from its test-jar, which includes only the classes listed in `ratchet-ui-backend/pom.xml`. `-DskipE2e` skips them.

`-DskipTests` skips only unit tests (Surefire, Vitest): Failsafe 3.6 ignores it, so the `*IT` tests and the browser tests still run. `-DskipITs` skips both; a quick build with no tests is `-DskipTests -DskipITs`.

The backend talks to Ratchet servers only through the Java SDK (`com.ratchetrelay:ratchet-sdk`), never through the CLI tools.

## Working rules

- Never run `git commit` or `git push`. The owner commits. Give one commit message per batch of work.
- Discuss before building. A new REST endpoint, table, public interface or module, or a change to the agreed design in `backend.md`, is agreed with the owner first. Take the agreed option for anything already decided.
- Work in phases (`backend.md` section 13), each in slices that fit one session.
- Never change the Java SDK or the server repositories from here: other sessions own them. Write the prompt for that session instead.

## Code rules

- Java 25 (`maven.compiler.release` 25), Spring Boot 4.2, Maven.
- Never use `var`. Write every type. Checkstyle enforces it.
- Format: Google Java format with its own 2-space indents (google-java-format, Google style, through Spotless). `./mvnw spotless:apply` fixes; `verify` fails on unformatted code.
- Code reads well to a human. Put as much on one line as makes sense. Where the formatter wraps badly (a generic or `extends` split across lines, deep continuation indents, a long chain inside a lambda), restructure the code: a named class or method, a local variable, one statement per call. Checkstyle (`ratchet-ui-build`) fails the build on:
  - a line of code indented more than 20 spaces (comments and text block contents aside);
  - a lambda body over 10 lines or an anonymous class over 20: name it (a method, often the body of a transaction, or a class);
  - a type parameter that is not one capital letter (never `O` or `I`) or a class-style name ending in `T` (`FilterT`);
  - a `@RestController` without `@Tag`, or an endpoint method without `@Operation`.
- SQL, JSON and other multi-line text go in text blocks (`"""`), not strings joined with `+`. Build an audit event, a body or a refusal before the call or transaction that uses it, or in a small named method (`noCluster(id)`), rather than inline.
- No blank line between a comment (Javadoc, block or `//`) and the code it describes.
- A control structure statement (`if`, `switch`, `for`, `while`, `do`, `try`, `synchronized`) has a blank line before and after it, unless it starts or ends its block. An `if`/`else` chain, `try`/`catch`/`finally` and `do`/`while` count as one; a comment above a structure goes with it, so the blank line goes above the comment. These two rules are checked by Checkstyle too; nothing fixes them for you.
- A commit that only reformats goes in `.git-blame-ignore-revs` (its full hash, after the owner commits it).
- Packages by layer under `com.ratchetrelay.ui` (`backend.md` section 2): `config` (`*Configuration`, and plumbing under its own names), `controller` (`*Controller`), `dto.<area>` (`*Request`/`*Response`), `model.<area>`, `exception`, `service` (`*Service`), `repository` (`*Repository`: the database and the SDK; called by services and by plumbing in `config`/`security`, never by controllers, DTOs or jobs), `security`, `event` (`*Event`), `job`, `crypto`, `mail`, `support`. Implementations go in `.impl` as `<Interface>Impl`. Ask the owner where any other kind of class goes.
- Services are interfaces; values are final classes. Builders are nested final classes. The exceptions: REST request and response bodies, and `@ConfigurationProperties` classes, are records.
- Properties only through `config.RatchetUiConfiguration` (`ratchet.ui.*`): never `@Value` or `Environment` (the one exception: `config.ConfigFileLoader`, which loads the wizard's config file before anything binds).
- Unchecked exceptions only.
- Storage through JDBC (`JdbcClient`) and Flyway; no JPA. PostgreSQL only (14 or later), from the variables the setup wizard names (`RATCHET_UI_DB_*` by default), opened at start when in force or by the wizard (`config.Database` starts closed); tests use PostgreSQL 14 through Testcontainers (`TestPostgres`, needs Docker).
- HTTPS on the app's port from the variables the setup wizard's TLS step names (`RATCHET_UI_TLS_*` by default), switched in the running app (`config.Tls`, no restart); the management port stays plain HTTP. Tests run on plain HTTP: `RunningUi` and `RunningApp` set `ratchet.ui.tls.enabled` false unless a test turns it back on (`SetupTlsTest`, `SetupTlsIT`).
- Secrets (keys, tokens, passwords, client secrets) never reach a log, an exception message, an audit record or a REST response. Tokens are stored only as hashes.
- REST under `/api`, JSON, errors as RFC 9457 problem details. A problem's `reason` and every enum value in a body (setup step ids, banner kinds, setting sources) are lower camel case (`staleVersion`, `firstAccount`), from the enum constant through `support.ApiNames.of` (`Problems.reason` for reasons), so the browser uses them as is; path segments stay kebab case.
- Every controller and endpoint is documented with Swagger annotations (springdoc): `@Tag` on the class; `@Operation(summary = ...)` on each endpoint; an `@ApiResponse` for the success status (no `content` when the return type is typed, `content = @Content(schema = @Schema(implementation = ...))` for `ResponseEntity<?>`) and one per error status particular to the endpoint, naming its `reason` values (no `content`: `OpenApiConfiguration` adds the problem body). An endpoint that calls a cluster carries `@ClusterCallResponses` (403, 422, 423, 502, 503, 504) and lists only its own 400, 404 and 409 reasons. An API change rewrites the committed `ratchet-ui-frontend/openapi.json` (`-Dopenapi.write=true` on `OpenApiDocumentTest`, see README).
- A REST body's record component that may be null (a response) or may be left out (a request) carries JSpecify `@Nullable` (`org.jspecify.annotations.Nullable`; on a nested type `ClusterResponse.@Nullable IssuerSummary`). The OpenAPI document marks it nullable and every other component required, and the frontend's types follow, so a missing `@Nullable` is a wrong type in the browser. Tests catch it: `RunningUi` holds every JSON answer under `/api` to the committed document (`ApiShapes`: required properties present, null only where the schema takes it, no property the document does not name).
- Name no other messaging product anywhere in code, Javadoc, comments, POMs or commit messages.

## Frontend rules (`ratchet-ui-frontend`)

- React 19 and TypeScript 6 (strict, `noUncheckedIndexedAccess`), React Router with hash routing (`createHashRouter`: every address is `/#/...`), TanStack Query, Radix primitives, CSS Modules on the design tokens in `src/styles/tokens.css` (components read only those variables). Every dependency pinned exactly (`.npmrc` `save-exact`), no install scripts (`ignore-scripts`).
- Format: Prettier, 4-space indents, 100 columns. `npm run format` fixes; `verify` fails on unformatted code or any ESLint error or warning.
- ESLint holds the same two layout rules as Checkstyle: blank lines around `if`, `for`, `while`, `do`, `switch` and `try` unless at the start or end of a block (`@stylistic/padding-line-between-statements`), and no blank line between a comment and its code (the local rule `eslint-rules/comment-hugs-code.js`).
- Every API call goes through `api` in `src/api/client.ts`, typed by path from the generated `src/api/schema.gen.d.ts` (`npm run generate`, from the committed `openapi.json`; never committed), wrapped in `read(...)` (the body) or `done(...)` (no body). Any answer outside 2xx is a thrown `ApiProblem`; compare reasons with `problem.is("staleVersion")`, which takes only known reasons.
- Values the API sends as plain strings (problem reasons, setup modes and steps, banner kinds, setting sources, user states) are unions in `src/api/values.ts`, kept by hand after the Java enums they name: a new reason or enum constant in a body changes that file in the same change.
- Unit tests sit beside their code (`*.test.ts(x)`), Vitest with Testing Library on jsdom, the backend faked with msw (`src/test/server.ts`); a call no handler answers fails the test. Find elements by role and label.
