> Detail for the handbook. If this page and the handbook disagree, follow [../PROMISE_LEDGER_HANDBOOK.md](../PROMISE_LEDGER_HANDBOOK.md).

# Startup, configuration, and secrets

## Trigger

Starting the API with `backend\mvnw.cmd spring-boot:run`, or starting a `@SpringBootTest`.

## Path

1. Spring Boot loads `backend/src/main/resources/application.properties`.
2. An active profile loads `application-local.properties` or `application-prod.properties` on top.
3. Flyway applies `backend/src/main/resources/db/migration/V1` through `V13` before Hibernate validates the schema (`spring.jpa.hibernate.ddl-auto=validate`).
4. `DemoUserInitializer` inserts the demo user when `app.demo-user.enabled` is true and that username is missing.
5. `SelectingLlmClient` is created, but it does not call a provider until an extract request runs.
6. `AwsSecretStore` talks to Secrets Manager only when `app.secrets.enabled` is true and a provider asks for a key.

No class starts a scheduler. Nothing publishes to a queue.

## Classes

| Class | Role |
| --- | --- |
| `com.promiseledger.PromiseLedgerApplication` | Spring Boot entry point |
| `DemoUserInitializer` | Creates the local demo user if missing |
| `com.promiseledger.secrets.AwsSecretStore` | Reads one secret string. On by profile, off by default |
| `com.promiseledger.secrets.SecretStore` | The interface the provider clients use |
| `SelectingLlmClient` | Picks Claude, Gemini, Ollama, or Grok from `llm.provider` |

## Data

Flyway writes `flyway_schema_history` and the application tables. The demo user is one row in `users` (id, username, password hash, timestamps). Startup does not read transcripts.

## Configuration

Datasource defaults match compose: host `localhost`, port `5432`, database `promiseledger`, user `promiseledger`, password `promiseledger`. Override with `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`. These defaults are in the committed properties file for local Docker. They are not a production secret store.

`app.secrets.enabled` defaults to false. The `local` profile sets it true and points `app.secrets.endpoint` at `http://localhost:4566`. The `prod` profile sets it true and leaves the endpoint empty so the AWS SDK uses its default credential chain. Secret ids default to `promise-ledger/anthropic-api-key`, `promise-ledger/gemini-api-key`, and `promise-ledger/xai-api-key`.

When Secrets Manager is on, a stored value wins. The matching environment variable is used only when that secret is missing. A connection or permission failure is not replaced by the environment variable. `scripts/provision-localstack-secrets.ps1` is the local provisioning script. Do not commit key values.

`logging.level.com.promiseledger` is INFO. The `local` profile raises `com.promiseledger.extraction` and `com.promiseledger.transcript` to DEBUG. DEBUG still does not log transcript text, prompts, or model bodies. Production stays at INFO. One package can be raised without editing a file, for example `LOGGING_LEVEL_COM_PROMISELEDGER_EXTRACTION=DEBUG`.

## Transactions

Flyway and the demo-user insert each use their own transaction. There is no application transaction around startup.

## Success and failure

Success is a listening port 8080 and a completed Flyway log through version 13. A migration error or a Hibernate validate error stops startup. A Secrets Manager failure stops startup when the profile has secrets enabled and the client cannot connect. It does not stop startup when secrets are disabled.

## Verify

From the repo root, `docker compose up -d --wait`, then from `backend/` run `.\mvnw.cmd spring-boot:run`. The Flyway log should list versions 1 through 13. This command was not re-run while writing this guide. The migration set was read from `db/migration`. `LedgerWorkflowTests` on 2026-11-25 applied those 13 migrations to an empty Testcontainers database.

## Not implemented

Centralized log shipping, CloudWatch dashboards, and distributed tracing. SCRUM-40 lists those as out of scope, and no such integration is in the repo. There is also no checked-in GitHub Actions or Jenkins pipeline.
