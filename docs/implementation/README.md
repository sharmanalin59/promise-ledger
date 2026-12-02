# Implementation guide

The canonical handbook is [PROMISE_LEDGER_HANDBOOK.md](PROMISE_LEDGER_HANDBOOK.md). Read that file first. This page and the other files in this folder are the earlier multi-file guide. They predate Flyway V15 and are supporting notes, not a second source of truth.

This folder is the older multi-file guide for SCRUM-40 through SCRUM-54. A feature is described as implemented only where a class, migration, or test was found. The "To Do" board note in [jira-traceability.md](jira-traceability.md) is the status on 2026-11-25, not the current board. Code status is [Chapter 17 of the handbook](PROMISE_LEDGER_HANDBOOK.md#ch-17).

Older product notes in `docs/01_PRODUCT_VISION.md` through `docs/07_SYSTEM_ARCHITECTURE.md` describe an earlier design. Prefer this folder and [docs/08_DOMAIN_SCHEMA.md](../08_DOMAIN_SCHEMA.md) when they disagree. Do not treat credibility scoring, scheduled ingestion, or a message queue as part of the running app. None of those are implemented.

## What runs

PromiseLedger is one Spring Boot process and one Vite app. There is no worker, outbox, or queue. `docker-compose.yml` comments that SQS can be added later. It is not enabled. LocalStack runs Secrets Manager only.

```mermaid
flowchart LR
  browser["Browser\nVite :5173"] -->|"cookie session\n/api"| api["Spring Boot\n:8080"]
  api --> pg["PostgreSQL 16\npgvector"]
  api --> llm["LLM provider\nGemini by default"]
  api -.-> sm["Secrets Manager\noptional\nLocalStack :4566"]
```

| Piece | Where | How it starts |
| --- | --- | --- |
| PostgreSQL 16 with pgvector | `docker-compose.yml` service `postgres`, container `promise-ledger-postgres` | `docker compose up -d --wait` from the repo root |
| Secrets Manager stand-in | service `localstack`, port 4566 | same compose command. Used only with the `local` profile |
| API | `backend/`, Spring Boot 4.1.1, Java 21 | `backend\mvnw.cmd spring-boot:run` |
| UI | `frontend/`, React 19, Vite 6 | `npm run dev` from `frontend/` |

The UI proxies `/api` to `http://localhost:8080` (`frontend/vite.config.ts`). The API allows cookies from `http://localhost:5173` unless `CORS_ALLOWED_ORIGINS` is set.

Extraction, reconciliation, and both quarterly assessments run inside the extract HTTP call. They are not background jobs. A provider timeout is the HTTP client's read timeout (120 seconds by default). There is no Resilience4j retry, circuit breaker, or rate limiter in `backend/pom.xml` or the Java sources.

## Workflow index

| Workflow | Document |
| --- | --- |
| Startup, configuration, secrets | [workflows/startup-and-secrets.md](workflows/startup-and-secrets.md) |
| Sign-in and session | [workflows/authentication.md](workflows/authentication.md) |
| Companies, transcripts, extraction, logs | [workflows/transcripts-and-extraction.md](workflows/transcripts-and-extraction.md) |
| Promise and development reconciliation, quarterly assessments | [workflows/reconciliation-and-assessments.md](workflows/reconciliation-and-assessments.md) |
| Analyst feedback, overrides, and the UI | [workflows/feedback-and-ui.md](workflows/feedback-and-ui.md) |
| Build and test | [workflows/build-and-test.md](workflows/build-and-test.md) |

## Other pages

| Page | Use it for |
| --- | --- |
| [code-map.md](code-map.md) | First files to open for each workflow |
| [database-and-api.md](database-and-api.md) | Tables, uniqueness rules, HTTP endpoints |
| [run-test-debug.md](run-test-debug.md) | PowerShell, IntelliJ, breakpoints, common failures |
| [jira-traceability.md](jira-traceability.md) | SCRUM-40–50 versus the code |
| [../08_DOMAIN_SCHEMA.md](../08_DOMAIN_SCHEMA.md) | Domain rules the services enforce |

## Limits that are in the code

- Five companies, seeded by Flyway V2: KPITTECH, COFORGE, NEWGEN, PERSISTENT, LTIM.
- Username and password session only. No OAuth and no roles.
- Quarters are calendar quarters in UTC: Q1 January–March, Q2 April–June, Q3 July–September, Q4 October–December. This is not an Indian fiscal year.
- Only `QUARTERLY` assessments are generated. The company-assessment table can store other types, but nothing writes them.
- A quarter with no progress record is insufficient evidence. It is not stored as a missed promise.
- A later quarter that does not mention a development does not resolve it.
- Embeddings rank promise candidates. They do not decide that two statements are the same promise.
- Analyst feedback and overrides are not added to model prompts.
- The original AI assessment row is not updated when an analyst records an override.
