> Detail for the handbook. If this page and the handbook disagree, follow [../PROMISE_LEDGER_HANDBOOK.md](../PROMISE_LEDGER_HANDBOOK.md).

# Build and test

## Trigger

A developer runs the Maven wrapper or `npm test`. There is no pipeline in the repository. No `.github/workflows` file is checked in, and Jenkins is not in `docker-compose.yml`.

## Backend test path

1. `backend/src/test/java/com/promiseledger/TestcontainersConfiguration.java` starts `pgvector/pgvector:pg16` as a PostgreSQL container, timezone UTC.
2. `@ServiceConnection` points Spring's datasource at that container. Tests do not use the compose database and do not use MySQL.
3. Flyway migrates the empty database, including `CREATE EXTENSION vector` (V6) and `promise_embeddings` (V9).
4. `backend/src/test/resources/application.properties` sets `embeddings.enabled=false`, so the default suite does not call Gemini embeddings. Reconciliation tests that need vectors set `embeddings.enabled=true` and replace `EmbeddingClient` with a Mockito bean.
5. Extraction and reconciliation tests set `llm.provider=claude` and replace `ClaudeClient` with `@MockitoBean`. `isConfigured()` must be stubbed true. Mockito's default for a boolean is false, and a false result is the 503 "provider unavailable" path.
6. `ClaudeLiveExtractionTests` is off unless both `CLAUDE_LIVE_TEST=true` and `ANTHROPIC_API_KEY` are set. It calls the real API and can incur a charge. Do not set those for a normal run.

Most API tests use `@SpringBootTest`, `@AutoConfigureMockMvc`, and `user("demo")` plus `csrf()`. They are not a separate unit-test layer. Docker must be running. A second Maven test process started immediately after another can fail with "Could not find a valid Docker environment". Run the command again. Do not delete the compose volume to fix that.

`@Transactional` tests roll back. Extraction tests that need the 409 path after commit are not transactional and delete rows in `afterEach`.

## Frontend test path

`frontend/package.json` script `test` is `vitest run`. `vite.config.ts` sets the jsdom environment. Tests mock `fetch`. They do not start the API.

## Commands

Exact commands, and which of them were executed for this guide, are in [../run-test-debug.md](../run-test-debug.md).

## Not implemented

A deployment workflow. `spring-boot:run` and `npm run dev` are the local run paths. There is no container image build for the API or the UI in the repo.
