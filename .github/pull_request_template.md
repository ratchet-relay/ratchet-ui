## What changed

<!-- What the change does and why. Name the issue it resolves, as "Fixes" followed by its number. -->

## How it was tested

<!-- The tests added or run: ./mvnw verify, with or without -DskipE2e, and anything checked by hand. -->

## Checklist

- [ ] Tests cover the change, including its failure cases.
- [ ] `./mvnw verify` passes: Spotless, Prettier, Checkstyle and ESLint are clean.
- [ ] An API change rewrites `ratchet-ui-frontend/openapi.json`, and a new reason or enum value updates `src/api/values.ts`.
- [ ] No secret (key, token, password, client secret) can reach a log, an exception, an audit record or a REST response.
- [ ] A new REST endpoint, table, public interface, module or design was agreed in an issue first.
