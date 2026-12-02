# Agent instructions

Read [docs/implementation/PROMISE_LEDGER_HANDBOOK.md](docs/implementation/PROMISE_LEDGER_HANDBOOK.md) before changing this project. That book matches the code. If a note under `docs/` disagrees with it, follow the book, then the code.

This file is the constraint list. It is not a second architecture guide.

## Product limits

- One Spring Boot process and one Vite app. No microservices, no worker, no queue, no outbox, no Kafka.
- Username and password sessions only. No OAuth, SSO, or roles.
- No payments or subscriptions.
- Five seeded companies. Do not add a sixth without an explicit request.
- Do not describe credibility scoring, filing ingestion, scheduled jobs, or CI/CD as implemented. They are not in the source.

## Domain rules that must stay

- A statement quote is evidence. A promise, a progress row, and a company development are different records.
- Business dates are the period being discussed (`ReportingDate`), not `Instant.now()` and not `updated_at`.
- A fiscal quarter is a calendar quarter. Q1 starts in January. Do not convert it to an Indian fiscal year.
- Legacy `promises.origin_date` stays null when a migration did not have a source date. Do not backfill it.
- Silence is not a missed promise. A missing later quarter does not resolve a development.
- An assessment override does not replace the generated assessment and is not copied onto the next version.
- One invalid promise or statement rejects the whole extraction response. Do not save the valid items and drop the rest.
- A quote must be in the transcript. The only allowed gap is a repeated PDF running header, as implemented in `PromiseExtractionService.quoteFound`.
- Gemini's extraction JSON schema is sent only by `GeminiClient.completeExtraction`. Reconciliation and assessment call `LlmClient.complete` and must not receive that schema.
- The duplicate transcript check is company + fiscal year + quarter. `content_hash` is not unique.
- Promise relationships are directional, same-company, and evidence-backed. Do not merge promises. Do not create a relationship from similarity alone.
- Do not use `SecurityContextHolder` inside a service. Feedback reads `@AuthenticationPrincipal`.
- Do not rewrite Flyway V1–V15. The next migration is V16.
- Hibernate `ddl-auto` stays `validate`. The JDBC URL stays `jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:promiseledger}`.
- Stage B search may use `BoundedSearchRunner` only after Stage A has persisted. Do not add a broker for that pool.
- Embeddings may rank candidates. They must not decide that two statements are the same promise.

## Tests and local data

- Backend tests: from `backend`, `.\mvnw.cmd test`. PowerShell needs quotes around `-Dtest=A,B`.
- `backend/src/test/resources/application.properties` keeps `embeddings.enabled=false` and the demo user enabled.
- Frontend tests: from `frontend`, `npm test`.
- Do not commit `mysql-export/`, SQL dumps, PDFs, `frontend.zip`, or secret files.
- Do not delete the Docker volumes `promise-ledger_postgres-data` or `promise-ledger_mysql-data` unless the user asks.
