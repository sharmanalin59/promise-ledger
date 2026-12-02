# Promise Ledger Handbook

| | |
| --- | --- |
| Document | `docs/implementation/PROMISE_LEDGER_HANDBOOK.md` |
| Version | 2026-12-02 |
| Status of this text | Describes the code after Flyway V15. When this line was first written, reconciliation, the login screen, activity pages, and extraction quote checks were in the working tree and were not all committed. The backend, including reconciliation and the quote checks, is now commit `c791f79`. The login screen and activity pages are now commit `fa58dbb`. |
| Readers | Project owner, interviewer, and a later coding agent |
| Scope | What the code, migrations, tests, and configuration actually do |

<a id="preface"></a>

## Preface

Promise Ledger tracks what a company's management said it would do, and what later statements say about that commitment. This book is the single document to read from beginning to end. Older notes in `docs/01` through `docs/08`, the SCRUM-55 audit files, and the other files under `docs/implementation/` are supporting context. Where they disagree with this book, this book follows the current Java, SQL, and tests.

Labels used throughout:

- **Implemented** — a class, migration, or configuration does this, and a test covers the behaviour where one exists.
- **Partial** — some of the intended behaviour exists.
- **Deferred** — named in code, schema, or comments, and not executed.
- **Missing** — not present. Do not describe it as a feature.

A test that exists is not the same as a test that was run. Chapter 18 records which commands were executed for this handbook.

<a id="quick-reference"></a>

## Quick reference

| Idea | Where to start |
| --- | --- |
| What the product stores | [Chapter 2](#ch-02) |
| How a transcript becomes records | [Chapter 6](#ch-06) |
| Why dates are not "now" | [Chapter 3](#ch-03) and [Chapter 14](#ch-14) |
| Stage A persist, then Stage B search | [Chapter 9](#ch-09) |
| Promise-to-promise links | [Chapter 10](#ch-10) |
| Why assessments do not rewrite history | [Chapter 11](#ch-11) |
| Tables and constraints | [Chapter 15](#ch-15) |
| How to run it | [Chapter 18](#ch-18) |
| What is not built | [Chapter 17](#ch-17) |
| Other documents | [Supporting documents](#supporting-documents) |

Local shape: one Spring Boot API on port 8080, one Vite UI on port 5173, PostgreSQL 16 with pgvector, optional LocalStack Secrets Manager on port 4566. No worker, queue, or outbox.

<a id="contents"></a>

## Contents

- [Preface](#preface)
- [Quick reference](#quick-reference)
- Part I — Domain
  - [Chapter 1. Purpose](#ch-01)
  - [Chapter 2. Records and how they connect](#ch-02)
  - [Chapter 3. Dates and the promise timeline](#ch-03)
- Part II — Workflows
  - [Chapter 4. Startup and secrets](#ch-04)
  - [Chapter 5. Sign-in](#ch-05)
  - [Chapter 6. Transcripts and extraction](#ch-06)
    - [Known data issue: Coforge FY2026 Q1](#coforge-fy2026-q1)
  - [Chapter 7. Promises, events, and progress](#ch-07)
  - [Chapter 8. Company developments](#ch-08)
  - [Chapter 9. Reconciliation](#ch-09)
  - [Chapter 10. Promise-to-promise relationships](#ch-10)
  - [Chapter 11. Assessments](#ch-11)
  - [Chapter 12. Feedback and the UI](#ch-12)
  - [Chapter 13. Runs and evidence](#ch-13)
- Part III — Decisions
  - [Chapter 14. Mechanisms and limits](#ch-14)
- Part IV — Data and API
  - [Chapter 15. Current schema](#ch-15)
  - [Chapter 16. API map](#ch-16)
- Part V — Status and operations
  - [Chapter 17. Feature catalogue and Jira](#ch-17)
  - [Chapter 18. Run, test, and demonstrate](#ch-18)
  - [Chapter 19. Keeping this book current](#ch-19)
- [Glossary](#glossary)
- [Index](#index)
- [Supporting documents](#supporting-documents)

---

<a id="supporting-documents"></a>

## Supporting documents

Read this book first. Open another file only for the narrower job in the table. None of those files replace a chapter here.

| Document | Purpose | When it is safe to use |
| --- | --- | --- |
| [README.md](../../README.md) | Project introduction, stack, and local setup | Setup commands. The product claims in older revisions of that file are corrected there |
| [AGENTS.md](../../AGENTS.md) | Rules for a later coding agent | Before changing code |
| [CLAUDE.md](../../CLAUDE.md) | Short always-on constraints | Same rules, shorter |
| [docs/LOCAL_DEVELOPMENT.md](../LOCAL_DEVELOPMENT.md) | Extra local commands | When this book's [Chapter 18](#ch-18) is not enough |
| [workflows/startup-and-secrets.md](workflows/startup-and-secrets.md) | Profile and secret order | [Chapter 4](#ch-04) |
| [workflows/authentication.md](workflows/authentication.md) | Session and CSRF detail | [Chapter 5](#ch-05) |
| [workflows/transcripts-and-extraction.md](workflows/transcripts-and-extraction.md) | Submit and extract steps | [Chapter 6](#ch-06) |
| [workflows/reconciliation-and-assessments.md](workflows/reconciliation-and-assessments.md) | Stage A, Stage B, assessments | [Chapter 9](#ch-09), [Chapter 11](#ch-11) |
| [workflows/feedback-and-ui.md](workflows/feedback-and-ui.md) | Feedback, overrides, pages | [Chapter 12](#ch-12) |
| [workflows/build-and-test.md](workflows/build-and-test.md) | Maven and Vitest commands | [Chapter 18](#ch-18) |
| [code-map.md](code-map.md) | First class to open | When a chapter says "open this" |
| [database-and-api.md](database-and-api.md) | Earlier table and route notes | [Chapter 15](#ch-15) and [Chapter 16](#ch-16) win on names |
| [jira-traceability.md](jira-traceability.md) | SCRUM-40–54 mapped to classes | [Chapter 17](#ch-17) |
| [docs/08_DOMAIN_SCHEMA.md](../08_DOMAIN_SCHEMA.md) | Earlier domain write-up | Relationship type names there are not the V15 `promise_relationships` types |
| [docs/01_PRODUCT_VISION.md](../01_PRODUCT_VISION.md) through [docs/07_SYSTEM_ARCHITECTURE.md](../07_SYSTEM_ARCHITECTURE.md) | Early product notes | Planned ideas. Not a list of what runs |
| [docs/06_FUTURE_SCOPE.md](../06_FUTURE_SCOPE.md) | Explicitly deferred product ideas | Not implemented |
| SCRUM-55 audits under `docs/` | Point-in-time review through V14 | Column lists only. [Chapter 15](#ch-15) for V15 names |

---

<a id="part-i"></a>

# Part I — Domain

<a id="ch-01"></a>

## Chapter 1. Purpose

**Status: Implemented** for a five-company MVP. Username and password sessions only. No payments, roles, or microservices.

Promise Ledger answers one question: what did management commit to, and what did later statements say about it?

A person signs in, picks one of the seeded companies, stores an earnings-call transcript for a fiscal quarter, and asks the API to extract statements. Extraction calls one LLM provider. The model returns quotes. The application stores each quote as evidence, then classifies it into promises, progress, or company developments. Later transcripts can attach to earlier promises. Each affected quarter can get a new assessment version. Nothing is overwritten in place when a later quarter changes the story.

The audience is an analyst using the local UI, or a caller using the Postman collection. There is no public signup and no role split. Any signed-in user can submit a transcript, extract it, leave feedback, and record an assessment override.

<a id="ch-02"></a>

## Chapter 2. Records and how they connect

**Status: Implemented.** Java class names and table names diverged in V15. Use the table when talking about the database, and the class when talking about code.

| Business name | Java class | Table | What it is |
| --- | --- | --- | --- |
| Company | `Company` | `companies` | One of five seeded companies |
| Transcript | `Transcript` | `transcripts` | One uploaded call for one company and one fiscal quarter |
| Statement / evidence | `StatementReference` | `statement_references` | One quote, with categories and a reporting date |
| Promise | `Promise` | `promises` | A canonical commitment. Legacy rows may have a null origin date |
| Promise event | `PromiseEvent` | `promise_events` | Created, reaffirmed, revised, or withdrawn |
| Promise progress | `ProgressObservation` | `promise_progress` | A dated progress fact. `promise_id` may be null until a later match |
| Company development | `CompanyDevelopment` | `company_developments` | An ongoing company fact, separate from a promise |
| Development update | `DevelopmentUpdate` | `company_development_updates` | One dated entry. The first is created with the development. Later ones append |
| Promise–update support | `PromiseDevelopmentSupport` | `promise_development_supports` | Evidence that one update bears on one promise |
| Promise relationship | `PromiseRelationship` | `promise_relationships` | A directional, evidence-backed link between two promises of the same company |
| Reconciliation decision | `PromiseReconciliation`, `DevelopmentReconciliation` | `promise_reconciliations`, `development_reconciliations` | What the classifier decided for one statement |
| Run | `ReconciliationRun` | `reconciliation_runs` | One extract or retry, plus a search summary |
| Promise assessment | `PromiseAssessment` | `promise_assessments` | A versioned quarterly reading of one promise |
| Company assessment | `CompanyAssessment` | `company_assessments` | A versioned quarterly reading of one company |
| Feedback / override | `AnalystFeedback`, `AssessmentOverride` | `analyst_feedback`, `assessment_overrides` | Private notes, and an append-only human correction |

A statement is not a promise. A promise is not a development. Progress is not a development update. One quote becomes both only when it contains two distinct facts. `StatementRouting.promiseStatements` sends a development-only quote to the development path and keeps it off the promise path.

<a id="ch-02-diagram"></a>

### Current cardinalities

This is the schema after V15. It is not the proposed diagram in `docs/ER_DIAGRAM_PROPOSED.md`.

```mermaid
erDiagram
  companies ||--o{ transcripts : has
  transcripts ||--o{ statement_references : quotes
  statement_references ||--o{ statement_reference_categories : tagged
  companies ||--o{ promises : owns
  promises ||--o{ promise_events : history
  promises ||--o{ promise_progress : "progress, promise optional"
  companies ||--o{ company_developments : owns
  company_developments ||--o{ company_development_updates : appends
  promises ||--o{ promise_developments : "parent link"
  promise_developments ||--o{ promise_development_supports : evidence
  company_development_updates ||--o{ promise_development_supports : cited
  promises ||--o{ promise_relationships : "from"
  promises ||--o{ promise_relationships : "to"
  transcripts ||--o{ reconciliation_runs : triggers
  reconciliation_runs ||--o{ reconciliation_run_scans : scans
```

Parent `promise_developments` still links a promise to a development. The dated evidence lives on `promise_development_supports`, one row per development link and update. See [Chapter 15](#ch-15).

<a id="ch-03"></a>

## Chapter 3. Dates and the promise timeline

**Status: Implemented** for new rows. **Partial** for legacy rows: V15 does not invent an `origin_date` for promises that were migrated without one.

Every business date is the period the speaker was talking about, not the moment the row was inserted.

| Record | Date column | Precision |
| --- | --- | --- |
| Statement | `effective_date` | `DAY` or `QUARTER` |
| Promise | `origin_date`, `origin_date_precision` | Set from the transcript quarter on create |
| Promise event | `effective_date` | Same as its statement |
| Promise progress | `effective_date` | Same as its statement |
| Development | `first_reported_date`, `first_reported_precision` | First statement |
| Development | `latest_activity_date` | Latest update date |
| Development update | `effective_date` | That update's statement |

`ReportingDate` is the helper. `ReportingDate.quarter` builds a quarter start. `ReportingDate.of` reads a statement. `ReportingDate.instant` turns that date into `effectiveDate.atStartOfDay(UTC)` for the older timestamp columns. `StatementReference` fills a missing effective date from the transcript quarter in `@PrePersist`, with precision `QUARTER`. The application does not invent a day inside a quarter.

`updated_at` and ingestion time are not source dates. Progress rows are not backfilled from `observed_at`, because that column was the insert time.

A fiscal quarter in this codebase is a calendar quarter in UTC, not an Indian fiscal year. Q1 is January–March, Q2 April–June, Q3 July–September, Q4 October–December. `ReportingDate.quarter` and both assessment services use month `((quarter - 1) * 3) + 1` as the period start. The label "FY2027 Q2" is the year and quarter the user stored. It is not converted to April–March.

`PromiseQueryService` builds `timeline` on `GET /api/promises/{id}` from three kinds, sorted by effective date:

1. `PROMISE_EVENT`, including the creation event
2. `PROMISE_PROGRESS`
3. `COMPANY_DEVELOPMENT_UPDATE` for updates linked to that promise

The older `events` and `observations` arrays remain so the current UI tests still read them. The UI was not redesigned to render `timeline`. **Partial** on the screen, **Implemented** on the API.

```mermaid
sequenceDiagram
  participant API as PromiseController
  participant Q as PromiseQueryService
  participant DB as PostgreSQL
  API->>Q: get(promiseId)
  Q->>DB: promise, events, progress, supports
  Q->>Q: sort by effective date
  Q-->>API: timeline plus existing arrays
```

Open `backend/src/main/java/com/promiseledger/promise/PromiseQueryService.java` and `PromiseController.get`.

---

<a id="part-ii"></a>

# Part II — Workflows

<a id="ch-04"></a>

## Chapter 4. Startup and secrets

**Status: Implemented** locally. **Missing** as a deployed environment. There is no CI pipeline in the repo.

```mermaid
sequenceDiagram
  participant Dev as PowerShell
  participant Compose as docker compose
  participant PG as PostgreSQL 16
  participant Boot as PromiseLedgerApplication
  participant Flyway as Flyway V1 to V15
  Dev->>Compose: docker compose up -d --wait
  Compose->>PG: pgvector/pgvector:pg16 on port 5432
  Dev->>Boot: mvnw spring-boot:run
  Boot->>Flyway: migrate
  Flyway->>PG: validate ddl-auto
  Boot->>Boot: DemoUserInitializer if enabled
```

| Step | Class or file | What it does |
| --- | --- | --- |
| Process start | `PromiseLedgerApplication` | One monolith |
| Schema | `backend/src/main/resources/db/migration/V1` … `V15` | Flyway owns DDL. Hibernate `ddl-auto=validate` |
| JDBC | `application.properties` | `jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:promiseledger}` |
| Demo user | `DemoUserInitializer` | Creates the user from `app.demo-user.*` when missing |
| Secrets | `SecretStore`, `AwsSecretStore`, `ProviderApiKeys` | Off unless `app.secrets.enabled=true`. Used by the `local` or `prod` profile |

LocalStack is in `docker-compose.yml` with `SERVICES: secretsmanager` on port 4566. The compose comment says SQS can be added later. It is not enabled. **Deferred.**

Provider keys have no default. `llm.provider` defaults to `gemini`. Timeouts default to 120 seconds on each HTTP client. A missing key fails the provider call. It does not fall back to another provider.

<a id="ch-05"></a>

## Chapter 5. Sign-in

**Status: Implemented.** Session cookie. No OAuth, no roles.

```mermaid
sequenceDiagram
  participant UI as LoginPage
  participant Auth as AuthController
  participant Sec as SecurityFilterChain
  participant DB as users
  UI->>Auth: GET /api/auth/csrf
  Auth-->>UI: XSRF-TOKEN cookie
  UI->>Auth: POST /api/auth/login
  Auth->>Sec: UsernamePasswordAuthenticationFilter
  Sec->>DB: load user
  Sec-->>UI: JSESSIONID
  UI->>Auth: GET /api/auth/me
```

| Piece | Location |
| --- | --- |
| Routes | `AuthController`: `/api/auth/csrf`, `/api/auth/login`, `/api/auth/me` |
| Rules | `SecurityConfig` |
| Cookie | `JSESSIONID`, HttpOnly, SameSite Lax, 30 minutes |
| CSRF | Cookie `XSRF-TOKEN`, header `X-XSRF-TOKEN` |
| UI gate | `frontend/src/App.tsx` wraps pages in `Protected` |

The local default username and password are the `app.demo-user.username` and `app.demo-user.password` values. In `application.properties` both default to `demo`, and only when `app.demo-user.enabled` is true. Tests set the same three properties. Do not look up the current user with `SecurityContextHolder` inside a service. Feedback uses `@AuthenticationPrincipal` because that lookup is empty under this security setup.

`POST /api/auth/logout` returns 204, deletes `JSESSIONID` and `XSRF-TOKEN`, and invalidates the session. The sign-in page is `LoginPage`. It keeps the username and password form, and it shows the headline "Track what management promises. Measure what gets delivered." with the supporting sentence "Follow management commentary across quarters. Track promises, progress, company developments and evidence-backed assessments." A drawn quarterly timeline sits beside the form. Under 860px the form is ordered first. The screen does not change authentication. Login lowercases the username. After a successful sign-in the page goes to `/companies`, unless the route guard stored a `from` path, in which case an already-authenticated visit returns there.

CORS allows `http://localhost:5173` unless `CORS_ALLOWED_ORIGINS` is set. The Vite dev server proxies `/api` to port 8080.

<a id="ch-06"></a>

## Chapter 6. Transcripts and extraction

**Status: Implemented** as a synchronous call inside the HTTP request. **Missing:** a queue, a worker, and retries around the provider.

### Business steps

1. The user opens `/transcripts/upload` or calls `POST /api/transcripts` or `POST /api/transcripts/pdf`.
2. The API stores the transcript for one company and one fiscal quarter. PDF upload extracts text with PDFBox and stores that text. It does not call the model.
3. A second transcript for the same company, fiscal year, and quarter is rejected with 409. The unique key is `uk_transcripts_company_period`. The same text may be stored again under a different quarter. `content_hash` is indexed and is not unique.
4. The user starts extraction from the quarter or transcript screen, or calls `POST /api/transcripts/{id}/extract`.
5. The model returns a JSON object with `promises` and `statements`. Either list may be empty.
6. The service validates the whole object. One invalid promise or statement rejects the response. Nothing from that response is saved, and the transcript status becomes `FAILED`.
7. A valid response saves promise rows from the `promises` array and statement rows from the `statements` array, then sets `EXTRACTED`. Statement categories do not create those promise rows. Reconciliation, which runs next, is what turns statement categories into events, progress, and developments.
8. Reconciliation and assessments run before the HTTP call returns. A classifier failure is recorded on the run. It does not fail the extract HTTP call and it does not roll back the rows saved in step 7.

### Technical path

```mermaid
sequenceDiagram
  participant UI as TranscriptPage
  participant TC as TranscriptController
  participant TS as TranscriptService
  participant EC as ExtractionController
  participant ES as PromiseExtractionService
  participant LLM as LlmClient
  participant RS as ReconciliationRunService
  participant DB as PostgreSQL
  UI->>TC: POST /api/transcripts
  TC->>TS: create
  TS->>TS: ContentHash.sha256
  TS->>DB: insert transcripts
  UI->>EC: POST /api/transcripts/{id}/extract
  EC->>ES: extract
  ES->>LLM: prompt promise-extraction.txt
  LLM-->>ES: JSON
  ES->>ES: validate and reject bad output
  ES->>DB: statement_references
  ES->>RS: execute
  RS->>DB: canonical rows, run, assessments
  RS-->>EC: run id
```

| Step | Open this |
| --- | --- |
| Submit text or PDF | `TranscriptController`, `TranscriptService` |
| Hash | `ContentHash.sha256` |
| Extract | `ExtractionController.extract`, `PromiseExtractionService` |
| Prompt | `backend/src/main/resources/prompts/promise-extraction.txt` |
| Provider | `LlmClient` and the Claude, Gemini, Ollama, or Grok client selected by `llm.provider` |
| Origin date | `PromiseExtractionService.toPromise` uses `ReportingDate.quarter` |

`content_hash` is the SHA-256 of the stored text. It is not the duplicate check. Uploading the same PDF to another fiscal quarter creates another row with the same hash. A repeat of the same company and quarter is the 409.

Idempotency for a quote is `uk_statement_references_identity` on `(source_document_id, quote_hash, COALESCE(source_location, ''))`.

```java
public static String sha256(String text) {
    byte[] digest = MessageDigest.getInstance("SHA-256")
            .digest(text.getBytes(StandardCharsets.UTF_8));
    return HexFormat.of().formatHex(digest);
}
```

That method is `ContentHash.sha256` in `backend/src/main/java/com/promiseledger/transcript/ContentHash.java`.

Validation, in `PromiseExtractionService.parseAndValidate`:

- The body must be JSON with `promises` and `statements`. Markdown fences around the JSON are stripped. Unknown JSON fields are ignored.
- Bean validation applies the sizes and enums in `ExtractionOutput`. Promise importance is `HIGH`, `MEDIUM`, or `LOW`. Statement categories are the closed set in the prompt. Attribution is `REPORTED` or `INFERRED`. An `INFERRED` statement needs an interpretation.
- `sourceQuote` and `exactQuote` must occur in the transcript after whitespace is collapsed and a few punctuation characters are normalized. A quote may also skip a PDF running header, and only that header: the same short lines must sit immediately before `Page N of M` at least three times. Skipping spoken words still fails.
- If any check fails, the HTTP status is 502 and the detail still begins "Claude returned…", including when the provider is Gemini. The `errors` array names the fields. A rejected category includes the value the model sent. No promise from that response is saved.

Gemini extraction calls `GeminiClient.completeExtraction`. That request sets `responseMimeType=application/json` and a response schema whose category and importance enums are the same closed sets. Reconciliation, development matching, and both assessment services call `LlmClient.complete`, which does not send that schema. Sending it on those calls forces Gemini to return `promises` and `statements`, which then fail bean validation (`outcome` or `summary` is missing). Claude, Ollama, and Grok never send the schema. The server checks every provider the same way. A schema does not replace validation.

The tests call a later stage's failure "Classifier output was rejected" when a stub returns a payload that stage does not accept. The message includes the bean-validation path, such as `outcome: must not be blank` or `summary: must not be blank`. That is reconciliation or assessment, not this extract validation. Provider HTTP failures, including a stubbed 529, are logged and kept on the run. There is no provider retry.

<a id="coforge-fy2026-q1"></a>

### Known data issue: Coforge FY2026 Q1

**Do not modify or delete these rows as part of a code change.** This is a correction proposal for a reviewed data change.

The local database has two Coforge transcripts with the same `content_hash` (`f64e8b63a860b495d7aa63322e5b950542c007607b3024c4fd2623deb383ef75`):

| Stored label | Id | What the text is |
| --- | --- | --- |
| FY2026 Q1 | `2ef63446-1c4b-4e82-a4e5-117cb82f9777` | The Coforge earnings call dated 23 October 2026, which the PDF itself calls Q2 FY2027. Created from the MySQL import. Status EXTRACTED. Sixteen promises and company assessment version 1 (period 2026-01-01 to 2026-03-31) hang off this row. |
| FY2027 Q2 | `ebace3c1-5287-4a00-b819-7ef4ae57274a` | The same call, uploaded with the matching year and quarter. This is the canonical copy. |

The unique key is company + fiscal year + quarter, not the hash. Relabeling the FY2026 Q1 row to FY2027 Q2 would collide with the canonical row. Overwriting either text would drop or rewrite evidence that analysts may already have read.

Safe correction, when someone reviews it:

1. Leave both transcript rows in place.
2. Treat FY2027 Q2 (`ebace3c1-5287-4a00-b819-7ef4ae57274a`) as the canonical text for that call.
3. Leave the sixteen promises and the FY2026 Q1 assessment attached to `2ef63446-1c4b-4e82-a4e5-117cb82f9777`. Their origin dates follow the stored FY2026 Q1 label, which is the calendar quarter January–March 2026, not the October 2026 call.
4. A later correction that moves those promises onto the FY2027 Q2 transcript has to be a reviewed data change: new origin dates, a new assessment period, and a check that quote identity and reconciliation rows still point at the right document. It is not a silent update and not a delete of the imported row.

**Partial (SCRUM-40):** logs include transcript id, run id, and stage. They do not include token counts. There is no tracing backend. A provider failure can include a stack trace. Later reconciliation failures log the message.

<a id="ch-07"></a>

## Chapter 7. Promises, events, and progress

**Status: Implemented.**

A new commitment (`PROMISE_NEW`) creates a `promises` row and a creation `promise_events` row. The origin date is the transcript quarter, not the wall clock. A later statement about that same commitment becomes another event:

| Category | Event |
| --- | --- |
| `PROMISE_REAFFIRMED` | Reaffirmed |
| `PROMISE_REVISED` | Revised |
| Withdrawal wording the reconciler accepts | Withdrawn |

`DEADLINE_EXTENDED` is allowed by a database check and written by no class. **Deferred.**

`PROMISE_PROGRESS` always stores a `promise_progress` row, even when no eligible promise exists yet. `promise_id` is nullable. The row stays unlinked, with a reconciliation outcome of `UNRELATED` or `REVIEW_REQUIRED`, until a later search finds an eligible promise. Eligible means the promise origin is null or not after the progress date. A null origin is legacy data, not permission to invent a date.

`ReconciliationService.observe` / `recordProgress` is idempotent for a statement id. A second pass does not insert a second progress row for the same quote.

Candidate search for a promise uses the statement title and context. Embeddings, when enabled, only reorder candidates. They do not decide the match. See [Chapter 14](#ch-14).

Open `ReconciliationService` in `backend/src/main/java/com/promiseledger/reconciliation/ReconciliationService.java`.

<a id="ch-08"></a>

## Chapter 8. Company developments

**Status: Implemented.**

```mermaid
sequenceDiagram
  participant Run as ReconciliationRunService
  participant Dev as DevelopmentReconciliationService
  participant LLM as LlmClient
  participant DB as company_developments
  Run->>Dev: reconcile(statement)
  Dev->>DB: candidates for this company
  Dev->>LLM: classify new, continue, or resolve
  alt new development
    Dev->>DB: insert development
    Dev->>DB: insert first company_development_updates row
  else existing development
    Dev->>DB: insert another update
    Dev->>DB: set latest_activity_date
  end
```

Identity resolution stays inside `DevelopmentReconciliationService`. It is not parallel. A new development gets one automatic first dated update. A later quarter appends another update. It does not overwrite the first. `UPDATE` does not set the development to `RESOLVED`. Resolution happens only when the model says the development is resolved.

`linkPromise` writes `promise_developments` if needed and a `promise_development_supports` row for that update. It skips the link when the promise origin date is after the update date. A parent impact is filled only when it is still null. Later impacts stay on the support row.

`uk_promise_development_supports` is `(promise_development_id, company_development_update_id)`.

One statement is not saved as both progress and a development update unless it has both a development category and a commitment category (`PROMISE_NEW`, `PROMISE_REAFFIRMED`, or `PROMISE_REVISED`). That split is `StatementRouting`.

Open `DevelopmentReconciliationService` and `StatementRouting`.

<a id="ch-09"></a>

## Chapter 9. Reconciliation

**Status: Implemented** inside the extract call and on `POST /api/transcripts/{id}/reconcile`. **Missing:** Kafka, another queue, and a scheduled job.

### Business steps

Stage A stores facts. Stage B searches for relationships after those facts exist. The searches do not create a second copy of a record Stage A already stored.

Stage A, in order:

1. Promise-side statements, commitments before progress-only.
2. Development-side statements, including a quote that is only a development.
3. The existing forward pass: a new promise can still be reconciled against later unlinked statements. `BidirectionalReconciliationTests` depends on a first-quarter promise finding second-quarter progress.

Stage B, after that persistence, runs only independent searches:

| Task | Anchor date | What it may do |
| --- | --- | --- |
| New promise to later progress and later development updates | Promise origin, not the latest event | Link existing rows. It does not create another development |
| New or updated development to older promises | The individual update date, not the parent development's first date | Support row only if the promise is old enough |
| Unlinked progress to older promises | The progress row's own date | Leave it unresolved when nothing matches |
| New promise to other same-company promises | Evidence on the source statement | Insert a relationship or skip it |

A development is not matched forward onto a promise that was created in a later period. An uncertain match is not forced.

### Technical path

`ReconciliationRunService.execute` is the orchestrator.

```mermaid
sequenceDiagram
  participant S as ReconciliationRunService.execute
  participant R as ReconciliationService
  participant D as DevelopmentReconciliationService
  participant B as BoundedSearchRunner
  participant Rel as RelationshipSearchService
  participant A as Assessment services
  S->>R: Stage A promise statements
  S->>D: Stage A development statements
  S->>R: forward release of later unlinked statements
  S->>Rel: search
  Rel->>B: relatePromise, linkLaterUpdates, linkUnlinkedProgress
  B-->>S: counts and failures
  S->>S: setSearchSummary
  S->>A: assess changed quarters
```

Stage A uses the existing per-statement `TransactionTemplate`. Stage B uses a pool only when no transaction is active. If a Spring test transaction is open, or there is only one task, the work runs on the caller thread so workers can see uncommitted rows.

```java
if (tasks.size() == 1 || TransactionSynchronizationManager.isActualTransactionActive()) {
    tasks.forEach(Runnable::run);
    return;
}
```

That check is `BoundedSearchRunner.run`. The pool size is `reconciliation.search-concurrency`, default 4. Threads are daemon threads named `reconciliation-search`. The pool is shut down in `@PreDestroy`.

`RelationshipSearchService` is not `@Transactional`, so a production call can use the pool after Stage A commits. The summary stored on `reconciliation_runs.search_summary` looks like `tasks=… relationships=… updateLinks=… progressLinks=… failures=…`. The same text is on the run detail API.

A classifier reply is rejected when bean validation fails or a cited id is not one of the supplied statements or candidates. The rejection names the field (`outcome: must not be blank`, `summary: must not be blank`, and the same form for the other constraints). It does not save a decision and it does not roll back statements already stored by extraction. Gemini must not be given the extraction response schema on this call. That schema is only on `completeExtraction`.

Each statement commits in its own transaction. The run then counts outcomes with `summarizeByRunId`, which reads the fiscal year and quarter in the query. It does not load the statement after that session has closed. `findNewPromiseIdsByRunId` does the same for the promise id used by Stage B.

Open `ReconciliationRunService`, `BoundedSearchRunner`, and `RelationshipSearchService`.

<a id="ch-10"></a>

## Chapter 10. Promise-to-promise relationships

**Status: Implemented** on the API. **Partial** in the UI: the detail payload includes `promiseRelationships`, and the page was not redesigned.

Relationships are directional and same-company. Types: `DEPENDS_ON`, `ENABLES`, `BLOCKS`, `CONTRIBUTES_TO`, `PREREQUISITE_FOR`. Each row stores an explanation, one or more supporting statements, attribution `REPORTED` or `INFERRED`, review `ACCEPTED` or `REVIEW_REQUIRED`, and the run id. Semantic similarity alone does not create a row. An uncertain link stays `REVIEW_REQUIRED`. Promises are never merged.

The prompt is `backend/src/main/resources/prompts/promise-relationship.txt`. The parser accepts `{"relationships":[...]}` or one object. The evidence statement id must be the statement that was supplied. `RelationshipTaskService` checks `exists` before `saveAndFlush`. A unique violation is caught and logged as a duplicate. There is no savepoint. `JpaTransactionManager` rejects nested transactions, and a constraint failure inside an open transaction aborts the PostgreSQL transaction. The happy path relies on the exists check. The unique key is `(from_promise_id, to_promise_id, relationship_type)`, and the two promise ids must differ.

`reconciliation_run_id` is a real foreign key. A test that searches with a random UUID must insert a `reconciliation_runs` row first. The trigger value is `TRANSCRIPT_EXTRACTED` or `RETRY`.

Open `RelationshipTaskService.saveOnce` and `PromiseRelationship`.

<a id="ch-11"></a>

## Chapter 11. Assessments

**Status: Implemented** for quarterly promise and company assessments. **Missing:** half-year, nine-month, and annual assessments. **Missing:** credibility scores.

After reconciliation, the run asks `PromiseAssessmentService` and `CompanyAssessmentService` to refresh only quarters whose inputs changed.

Rules that are in the code:

- No progress record skips the model and stores insufficient evidence. `MISSED` is not inferred from silence.
- A sparse company quarter stores one fixed sentence and does not call the model.
- A new version is inserted. The previous version stays.
- The reason text is either `Generated from FY{year} Q{quarter} transcript.` or `Regenerated because a newly uploaded FY{year} Q{quarter} transcript revealed evidence relevant to this assessment.`

Those strings are in both assessment services, around the version insert. Prompts are `prompts/promise-assessment.txt` and `prompts/company-assessment.txt`. A company-assessment reply with a blank summary, a summary copied from supplied text, or a statement id that was not supplied is rejected. The log names the validation path. No version is inserted, and the previous version stays.

An analyst override does not replace the model row and is not copied onto a newer version. See [Chapter 12](#ch-12).

<a id="ch-12"></a>

## Chapter 12. Feedback and the UI

**Status: Implemented** for the pages below. **Partial** for timeline and promise relationships, which the API returns and the current pages do not feature.

| URL | Page | API it reads |
| --- | --- | --- |
| `/login` | `LoginPage` | `/api/auth/csrf`, `/api/auth/login` |
| `/companies` | `CompaniesPage` | `GET /api/companies` |
| `/companies/:companyId` | `CompanyPage` | ledger, quarters, promises |
| `/companies/:companyId/quarters/:year/:quarter` | `QuarterPage` | quarter workspace |
| `/companies/:companyId/promises` | `CompanySections` | company promise list |
| `/companies/:companyId/research` | `CompanySections` | quarterly research index |
| `/companies/:companyId/transcripts` | `CompanySections` | transcript index |
| `/companies/:companyId/developments` | `CompanySections` | development list, including the empty state |
| `/companies/:companyId/developments/:developmentId` | `DevelopmentPage` | one development and its updates |
| `/activity` | `ActivityPage` | No global run endpoint. The page reads each company ledger and that company's transcript runs |
| `/companies/:companyId/activity` | `CompanyActivityPage` | That company's runs. The crumb uses the company ticker |
| `/transcripts/upload` | `UploadTranscriptPage` | `POST /api/transcripts/pdf`. A 409 names the existing quarter and does not replace it |
| `/transcripts/:transcriptId` | `TranscriptPage` | transcript, extract, retry |
| `/promises/:promiseId` | `PromisePage` | `GET /api/promises/{id}` |

`POST /api/feedback` creates the author's note. `PUT /api/feedback/{feedbackId}` updates that author's own note. `POST /api/assessment-overrides` appends. Any signed-in user can do both. There is no role check. **Implemented** as designed for this MVP, which forbids RBAC. The override does not replace the AI assessment text.

The UI is React 19 and Vite 6, without Tailwind. An API process started before a new route existed returns a static-resource 404 until that process is restarted. This handbook does not restart a server that is already running.

<a id="ch-13"></a>

## Chapter 13. Runs and evidence

**Status: Implemented.**

Every extract or manual reconcile creates a `reconciliation_runs` row. Scans of other transcripts are `reconciliation_run_scans`, unique on `(run_id, direction, transcript_id)`.

| Method and path | Class |
| --- | --- |
| `POST /api/transcripts/{transcriptId}/extract` | `ExtractionController` then `ReconciliationRunService` |
| `POST /api/transcripts/{transcriptId}/reconcile` | `ReconciliationRunController` |
| `GET /api/transcripts/{transcriptId}/reconciliation-runs` | `ReconciliationRunController` |
| `GET /api/reconciliation-runs/{runId}` | `ReconciliationRunController` |

The run detail includes the search summary, outcomes, and failures. Statement rows remain the evidence. Events, progress, updates, supports, and promise relationships point back at those statements. Join tables keep the original column names `progress_observation_id` and `development_update_id` even though the parent tables were renamed.

---

<a id="part-iii"></a>

# Part III — Decisions

<a id="ch-14"></a>

## Chapter 14. Mechanisms and limits

Each row states what the code does, why that shape is in the tree, and the limit. "Inferred" means the reason is from the structure of the code, not from a comment that records a decision.

| Mechanism | Status | What the code does | Why it is shaped this way | Limit | Open |
| --- | --- | --- | --- | --- | --- |
| Transcript period | Implemented | Unique on company, fiscal year, and quarter | One stored call per company quarter | The same text in another quarter is another row. `content_hash` does not block it | `TranscriptService`, `uk_transcripts_company_period` |
| Transcript hash | Implemented | `ContentHash.sha256` on the text | Identifies the stored characters | Not a uniqueness constraint | `Transcript` |
| Quote identity | Implemented | Unique index on document, quote hash, and location | Retries must not duplicate evidence | Two different locations can store the same words | `V8__statement_reference_identity.sql` |
| Transaction per statement | Implemented | `TransactionTemplate` inside Stage A | One bad statement does not roll back the whole extract | Stage B must not run on other threads while that test transaction is open | `ReconciliationRunService` |
| Bounded search | Implemented | Pool of 4, or the caller thread | Independent searches can overlap after commit | Dependent identity resolution stays sequential so two threads cannot create the same development | `BoundedSearchRunner` |
| No nested savepoint | Implemented | `exists` then `saveAndFlush` | Spring's JPA transaction manager throws if code asks for a savepoint | A unique violation inside an open transaction aborts the rest of that transaction | `RelationshipTaskService.saveOnce` |
| LLM call | Implemented | One selected provider. Gemini is the default. Claude retries transient failures, opens its own circuit after repeated failures, and limits concurrent calls. A successful or failed extract writes `extraction_runs` (V16), including Claude token counts when the provider returns them | The model proposes structure. The database keeps the system of record | Resilience4j is not a dependency. Retry, the circuit, and the concurrency limit apply to Claude only. Gemini's extraction schema is only on `completeExtraction` | `LlmClient`, `ClaudeClient`, `GeminiClient` |
| Embeddings | Implemented, optional | pgvector rank, default on, tests set `embeddings.enabled=false` | Similar wording can surface a candidate | Rank is not a match and not a probability. A failed embedding call keeps structured search | `HybridCandidateRetriever`, `PromiseEmbeddingStore` |
| Reporting dates | Implemented for new rows | `ReportingDate` and columns from V15 | Chronology must follow the period being discussed | Legacy `origin_date` stays null. Precision `QUARTER` is not a day | `ReportingDate` |
| Assessment versions | Implemented | Insert a new row for a quarter whose inputs changed | Silence is not a miss, and an old reading stays readable | Only `QUARTERLY`. A new version does not inherit an override | `PromiseAssessmentService`, `CompanyAssessmentService` |
| Sessions | Implemented | `JSESSIONID` and CSRF cookie | The MVP forbids OAuth and roles | Any signed-in user can write feedback and overrides | `SecurityConfig` |
| Logging | Partial | Stage, ids, and failure messages. Claude failures also log attempt count and failure category | Enough to debug a local run | Token counts are stored on `extraction_runs`, not written to the log line. No trace id and no log shipping | `application.properties` `logging.level.com.promiseledger` |
| Queue / scheduler / outbox | Missing | Not in the Java sources | Compose mentions SQS as a later addition | Do not document a worker | `docker-compose.yml` comment |

The concurrency limit is an inferred fit for a synchronous monolith: the HTTP call waits for Stage B, so a small in-process pool is enough and a broker would be a second system.

---

<a id="part-iv"></a>

# Part IV — Data and API

<a id="ch-15"></a>

## Chapter 15. Current schema

**Status: Implemented** through `V15__reporting_dates_and_relationships.sql`. Do not rewrite V1–V15. The next migration would be V16.

V15 renames:

| Old table | Current table |
| --- | --- |
| `progress_observations` | `promise_progress` |
| `progress_observation_statements` | `promise_progress_statements` |
| `development_updates` | `company_development_updates` |
| `development_update_statements` | `company_development_update_statements` |

Java classes stay `ProgressObservation` and `DevelopmentUpdate`.

### Tables that the workflows write

| Table | Important constraints |
| --- | --- |
| `transcripts` | Company, fiscal year, quarter, `content_hash` |
| `statement_references` | `uk_statement_references_identity`. `effective_date`, `date_precision` in `DAY` or `QUARTER` |
| `statement_reference_categories` | Category check, including promise, development, financial, outlook, risk, opportunity, observation |
| `promises` | `origin_date` nullable on legacy rows. `origin_date_precision` |
| `promise_events` | `effective_date`, `date_precision` |
| `promise_progress` | `promise_id` nullable. Unique reconciliation per statement lives on `promise_reconciliations` |
| `promise_reconciliations` | `uk_promise_reconciliations_statement` |
| `company_developments` | `first_reported_date`, `first_reported_precision`, `latest_activity_date` |
| `company_development_updates` | `effective_date`, `date_precision` |
| `development_reconciliations` | `uk_development_reconciliations_statement` |
| `promise_developments` | Parent promise-to-development link |
| `promise_development_supports` | `uk_promise_development_supports` on the parent link and the update |
| `promise_relationships` | `uk_promise_relationships`. Check `from <> to`. Run FK `ON DELETE SET NULL` |
| `promise_relationship_statements` | Evidence join |
| `reconciliation_runs` | Trigger `TRANSCRIPT_EXTRACTED` or `RETRY`. `search_summary` |
| `reconciliation_run_scans` | `uk_reconciliation_run_scans` |
| `promise_embeddings` | `content_hash`, vector size 768 |
| `promise_assessments`, `company_assessments` | Versioned rows, not in-place updates |
| `analyst_feedback`, `assessment_overrides` | Feedback is per author. Overrides append |

`map_legacy_promises()` writes `promise_progress` and statement dates. It does not set `promises.origin_date`. `DomainMigrationTests` asserts a mapped legacy promise still has a null origin and a null deadline.

### Proposed versus current

`docs/ER_DIAGRAM_PROPOSED.md` and `docs/08_DOMAIN_SCHEMA.md` describe earlier or target shapes. They are not the running schema. In particular, the running progress table is `promise_progress`, the running update table is `company_development_updates`, and promise-to-promise rows exist only in `promise_relationships`.

Full column inventories from the SCRUM-55 audit are in `docs/DATABASE_SCHEMA_AUDIT.md` and `docs/ER_DIAGRAM_CURRENT.md`. Those files predate V15. Use this chapter for names introduced in V15, and those audits for the older column lists.

<a id="ch-16"></a>

## Chapter 16. API map

**Status: Implemented** for the routes below. The full request and response fields are in `docs/BACKEND_API_INVENTORY.md` and `postman/Promise-Ledger-Complete-API.postman_collection.json`. This chapter maps the route to the workflow.

All routes except login and the CSRF fetch require a session.

| Method and path | Controller | Chapter |
| --- | --- | --- |
| `GET /api/auth/csrf` | `AuthController` | [5](#ch-05) |
| `POST /api/auth/login` | `AuthController` | [5](#ch-05) |
| `GET /api/auth/me` | `AuthController` | [5](#ch-05) |
| `POST /api/auth/logout` | `SecurityConfig` logout | [5](#ch-05) |
| `GET /api/companies` | `CompanyController` | [12](#ch-12) |
| `GET /api/companies/{companyId}` | `CompanyController` | [12](#ch-12) |
| `GET /api/companies/{companyId}/developments` | `CompanyHistoryController` | [8](#ch-08) |
| `GET /api/companies/{companyId}/developments/{developmentId}` | `CompanyHistoryController` | [8](#ch-08) |
| `GET /api/companies/{companyId}/assessments` | `CompanyHistoryController` | [11](#ch-11) |
| `GET /api/companies/{companyId}/promises` | `CompanyHistoryController` | [7](#ch-07) |
| `GET /api/companies/{companyId}/quarters/{year}/{quarter}` | `CompanyHistoryController` | [12](#ch-12) |
| `POST /api/transcripts` | `TranscriptController` | [6](#ch-06) |
| `POST /api/transcripts/pdf` | `TranscriptController` | [6](#ch-06) |
| `GET /api/transcripts/{id}` | `TranscriptController` | [6](#ch-06) |
| `POST /api/transcripts/{id}/extract` | `ExtractionController` | [6](#ch-06) |
| `POST /api/transcripts/{id}/reconcile` | `ReconciliationRunController` | [9](#ch-09) |
| `GET /api/transcripts/{id}/reconciliation-runs` | `ReconciliationRunController` | [13](#ch-13) |
| `GET /api/reconciliation-runs/{runId}` | `ReconciliationRunController` | [13](#ch-13) |
| `GET /api/promises/{promiseId}` | `PromiseController` | [3](#ch-03) |
| `POST /api/feedback`, `GET /api/feedback`, `PUT /api/feedback/{feedbackId}` | `AnalystFeedbackController` | [12](#ch-12) |
| `POST /api/assessment-overrides`, `GET /api/assessment-overrides` | `AnalystFeedbackController` | [12](#ch-12) |

Promise detail adds `timeline` and `promiseRelationships` (`OUTGOING` or `INCOMING`) beside the existing arrays. Fiscal year on transcript submit is validated from 2000 to 2100 in `SubmitTranscriptRequest`. The quarter GET path does not repeat that check.

Postman environment: `postman/Promise-Ledger-Local.postman_environment.json`. Set the base URL to `http://localhost:8080`. Log in first so the collection can send the session cookie and `X-XSRF-TOKEN`. Do not put a provider API key in the collection.

---

<a id="part-v"></a>

# Part V — Status and operations

<a id="ch-17"></a>

## Chapter 17. Feature catalogue and Jira

Board status is not implementation status. This table is the code. "Test exists" means a class was found. Execution is in [Chapter 18](#ch-18).

### Implemented, partial, and not built

**Implemented:** five seeded companies; username and password sessions; CSRF; PDF and pasted transcript storage; synchronous extraction through Claude, Gemini, Ollama, or Grok; quote checks; statement references; promise rows from the model's promise list; reconciliation of statement categories into events, progress, and developments; Stage B search with a bounded pool; promise relationships on the API; quarterly promise and company assessments; analyst feedback and append-only overrides; company, quarter, promise, development, upload, and activity screens; the sign-in page with its headline and timeline figure.

**Partial:** the promise page does not feature the `timeline` or `promiseRelationships` arrays the API returns. Global activity is assembled in the browser because there is no single activity endpoint. Embeddings rank candidates and are off in tests. Logs have no token counts. Extract errors still say "Claude returned" for every provider. `DEADLINE_EXTENDED` is allowed in the database and written by no class. Legacy promises may have a null origin date. A development drill-down and a second assessment version exist in the code and appear only when reconciliation has produced those rows.

**Not built, including items named in older docs:** credibility scores, automatic verification against financial statements or filings, a queue, a worker, scheduled ingestion, Resilience4j, OAuth, roles, payments, half-year or annual assessments, a watchlist, CI, and a deployed environment. LocalStack in Compose is Secrets Manager only. The `prod` profile can read AWS Secrets Manager when someone starts the process that way. That is configuration, not a deployment that exists in this repository.



| Issue | In the code | Status | Deviation from the ticket text |
| --- | --- | --- | --- |
| SCRUM-40 | `PromiseExtractionService`, `TranscriptService` logs | Partial | No token counts, no retry log, no tracing |
| SCRUM-41 | `docker-compose.yml`, `V6`, `V9` pgvector | Implemented | No managed AWS database |
| SCRUM-42 | Domain tables through V15 | Implemented | Source document is `transcripts`. Legacy status and evidence columns remain. `DEADLINE_EXTENDED` has no writer |
| SCRUM-43 | Statement categories on extract | Implemented | The model cannot assign a quarter other than the transcript's |
| SCRUM-44 | `ReconciliationService`, hybrid retrieval | Implemented | Embeddings rank candidates. Tests turn them off |
| SCRUM-45 | `DevelopmentReconciliationService` | Implemented | Updates append. A missing quarter does not auto-resolve |
| SCRUM-46 | `PromiseAssessmentService`, V11 | Implemented | Silence does not become `MISSED` |
| SCRUM-47 | `CompanyAssessmentService`, V12 | Implemented | Only `QUARTERLY` |
| SCRUM-48 | `AnalystFeedbackService`, V13 | Implemented | No roles. Overrides do not carry onto the next AI version |
| SCRUM-49 | History API and React pages | Implemented | No half-year or annual sections |
| SCRUM-50 | `LedgerWorkflowTests` | Implemented | Does not mark a promise missed or a development resolved |
| SCRUM-53 | `ReconciliationRunService`, V14 | Implemented | No async queue. A later transcript links only after it has been extracted |
| SCRUM-54 | Company, quarter, and development workspace | Implemented | No annual assessment and no watchlist. The sign-in page headline and timeline figure are a separate UI change and are also implemented |
| SCRUM-42, 44, 45, 53, 58 dates and relationships | V15, `ReportingDate`, `RelationshipSearchService`, `promise_development_supports` | Implemented. Backend is commit `c791f79`. UI is commit `fa58dbb` | Legacy origin dates stay null. The UI still does not render the new timeline or relationship arrays. Before those two commits, this row was only in the working tree |
| SCRUM-55 | `docs/AUDIT_*.md` and the schema audits | Implemented as documents | Those audits predate V15 |
| Queue, scheduler, outbox, Resilience4j, payments, OAuth, RBAC | Not in source | Missing | Do not demo them |

<a id="ch-18"></a>

## Chapter 18. Run, test, and demonstrate

### Executed for this handbook

On 2026-12-01, from `backend`, with `JAVA_HOME` pointed at a JDK 21 install and `JAVA_TOOL_OPTIONS=-Djavax.net.ssl.trustStoreType=Windows-ROOT`:

`.\mvnw.cmd test`

Result: **BUILD SUCCESS**. Tests run: 165. Failures: 0. Errors: 0. Skipped: 1 (`ClaudeLiveExtractionTests`, which calls a live provider). The run included the V15 schema and the reconciliation classes in the working tree. Surefire lines about a fork JVM exiting after `System.exit(0)` were not failures. Logged classifier errors in tests (stubbed HTTP 529, rejected classifier JSON, one deliberate foreign-key failure) belong to tests that still passed.

On 2026-12-02 the same command was run again after the quote-matching and Gemini schema changes:

`.\mvnw.cmd test`

Result: **BUILD SUCCESS**. Tests run: 169. Failures: 0. Errors: 0. Skipped: 1 (the same live Claude test). From `frontend`, `npm test` (Vitest) passed 7 files and 11 tests, including `LoginPage.test.tsx`.

Later the same day, after Gemini's extraction schema was limited to `completeExtraction` and run counting stopped touching a closed Hibernate session:

`.\mvnw.cmd test`

Result: **BUILD SUCCESS**. Tests run: 173. Failures: 0. Errors: 0. Skipped: 1. Frontend `npm test` again passed 7 files and 11 tests. The four new tests reject an extraction-shaped classifier reply, prove a committed decision can be counted after its session closes, and prove a non-extraction Gemini call does not send the extraction schema.

After merging `origin/main` (SCRUM-31) the same day, `.\mvnw.cmd test` reported **BUILD SUCCESS**. Tests run: 181. Failures: 0. Errors: 0. Skipped: 1. The added tests cover Claude retry, the circuit breaker, and the concurrency limit. Frontend `npm test` again passed 7 files and 11 tests. A fresh PostgreSQL database applies V1 through V16. The existing local database still has V1–V15 only; V16 was not applied to it.

PowerShell splits a comma, so a focused run is quoted: `.\mvnw.cmd test "-Dtest=ReportingDateReconciliationTests"`.

### Documented from the repo, not re-run for this chapter

These commands match `docker-compose.yml`, `application.properties`, and `frontend/package.json`. They were not started again while writing this book, because an API on port 8080 and Vite on port 5173 were already in use.

```powershell
docker compose up -d --wait
cd backend
.\mvnw.cmd spring-boot:run
cd ..\frontend
npm run dev
```

PostgreSQL listens on `${DB_PORT:-5432}`. LocalStack listens on 4566. The API listens on 8080. Vite listens on 5173 and proxies `/api`.

IntelliJ: import `backend` as a Maven project, set the project SDK to Java 21, and run a test class from the gutter. That click path was not repeated in IntelliJ for this chapter. The Maven command above is the verified one.

Frontend unit tests (`LoginPage.test.tsx`, `CompanyPage.test.tsx`, `PromisePage.test.tsx`, `ActivityBoard.test.tsx`, and the other page tests) were executed on 2026-12-02, as recorded above. The 2026-12-01 pass did not run them.

### Demo script

1. Sign in through `/login` with the demo user from `app.demo-user.*`.
2. Open a company. Five companies are seeded.
3. Upload a short transcript for a fiscal quarter, or open an existing transcript.
4. Run extract. Wait for the HTTP call. It includes reconciliation and assessments.
5. Open `GET /api/reconciliation-runs/{runId}` and read `searchSummary`, outcomes, and failures.
6. Open the promise. Confirm events and progress. The JSON also has `timeline` and `promiseRelationships` even when the page still shows the older sections.
7. Open company developments. An empty list is a real empty history. Updates appear only when extraction stored a development category and reconciliation accepted it.
8. Upload a later quarter and extract again. A changed quarter gets a new assessment version whose reason starts with `Regenerated because`. A classifier rejection leaves the previous version in place.

Breakpoints, in order: `ExtractionController`, `PromiseExtractionService`, `ReconciliationRunService.execute`, `ReconciliationService`, `DevelopmentReconciliationService`, `RelationshipSearchService.search`, `PromiseAssessmentService`.

### Tests by workflow

| Workflow | Test class | What it locks |
| --- | --- | --- |
| Auth | `AuthApiTests` | Session, CSRF, demo user |
| Extract and quote identity | `PromiseExtractionApiTests`, `TranscriptQuoteMatchTest` | Validation, duplicate quotes, a quote split by a repeated PDF header, provider failures |
| Promise reconciliation | `ReconciliationTests` | Match, withdrawal, embeddings off |
| Dates, unlinked progress, relationships | `ReportingDateReconciliationTests` | V15 behaviour |
| Routing | `StatementRoutingTests` | Development-only quotes stay off the promise path |
| Developments | `DevelopmentReconciliationTests` | Append, resolve, no auto-resolve |
| Two directions and runs | `BidirectionalReconciliationTests` | Later progress, retry, scans |
| Assessments | `PromiseAssessmentTests`, `CompanyAssessmentTests` | Versions, silence, sparse quarters |
| Feedback | `AnalystFeedbackApiTests` | Update note, append override |
| History API | `CompanyHistoryApiTests`, `CompanyLedgerApiTests` | Pages' JSON |
| Two-quarter story | `LedgerWorkflowTests` | Provenance and no duplicates on retry |
| Schema | `DomainSchemaTests`, `DomainMigrationTests`, `MigrationTests`, `ExistingDataImportTests` | Flyway through 15, null legacy origin |
| Secrets | `SecretsTests` | Missing secret is not replaced by the environment |

`ClaudeLiveExtractionTests` is the skipped live test.

<a id="ch-19"></a>

## Chapter 19. Keeping this book current

When the code changes, update the chapter that owns the fact. Do not add a second handbook.

| Change | Update |
| --- | --- |
| New migration | [Chapter 15](#ch-15), and any workflow whose table moved |
| New or renamed public method on an orchestrator | The sequence diagram in that chapter |
| New API route | [Chapter 16](#ch-16) and the Postman collection |
| New provider, timeout, or pool size | [Chapter 14](#ch-14) and [Chapter 4](#ch-04) |
| A test run | [Chapter 18](#ch-18), with the command and the counts |
| A ticket accepted or a gap closed | [Chapter 17](#ch-17) |

Do not change application code in order to make this book true. If the book and the code disagree, fix the book or change the code in a separate ticket.

<a id="glossary"></a>

## Glossary

| Term | Meaning |
| --- | --- |
| Statement reference | One stored quote and its categories. The evidence for everything else |
| Promise | The canonical commitment |
| Promise event | A dated change to that commitment: created, reaffirmed, revised, withdrawn |
| Promise progress | A dated fact about how the work is going. It can exist before a promise is matched |
| Company development | A company fact that is not itself a promise |
| Company development update | One dated entry on that development. The first is created with it. Later entries append |
| Support | The row that ties one update to one promise, with the update's own date |
| Promise relationship | A directional, evidence-backed link between two promises. It does not merge them |
| Reconciliation run | The record of one extract or retry, including Stage B counts |
| Assessment version | A new quarterly reading. Older versions remain |
| Reporting date | The period the speaker meant. Precision is `DAY` or `QUARTER` |
| Origin date | The promise's creation period. Legacy rows may leave it null |
| Stage A | Persist promises, events, progress, developments, and updates |
| Stage B | Search for links after those rows exist |
| Quote hash | SHA-256 of the quote text, part of statement identity |
| Content hash | SHA-256 of the transcript text. It does not enforce one row per call |

<a id="index"></a>

## Index

- Assessments — [Chapter 11](#ch-11), [Chapter 14](#ch-14)
- Authentication — [Chapter 5](#ch-05)
- Bounded concurrency — [Chapter 9](#ch-09), [Chapter 14](#ch-14)
- Company development — [Chapter 8](#ch-08)
- Content hash — [Chapter 6](#ch-06), [Glossary](#glossary)
- CSRF — [Chapter 5](#ch-05)
- Dates — [Chapter 3](#ch-03), [Chapter 14](#ch-14)
- Demo user — [Chapter 5](#ch-05), [Chapter 18](#ch-18)
- Embeddings — [Chapter 14](#ch-14)
- Extraction — [Chapter 6](#ch-06)
- Feedback — [Chapter 12](#ch-12)
- Flyway V15 — [Chapter 15](#ch-15)
- Idempotency — [Chapter 6](#ch-06), [Chapter 14](#ch-14)
- LLM providers — [Chapter 4](#ch-04), [Chapter 14](#ch-14)
- LocalStack — [Chapter 4](#ch-04)
- Logging — [Chapter 6](#ch-06), [Chapter 14](#ch-14)
- Postman — [Chapter 16](#ch-16)
- Promise event — [Chapter 7](#ch-07)
- Promise progress — [Chapter 7](#ch-07)
- Promise relationship — [Chapter 10](#ch-10)
- Reconciliation run — [Chapter 13](#ch-13)
- Resilience4j — [Chapter 14](#ch-14) (not a dependency)
- Schema — [Chapter 15](#ch-15)
- Stage A and Stage B — [Chapter 9](#ch-09)
- Tests — [Chapter 18](#ch-18)
- Timeline — [Chapter 3](#ch-03)
- Transcript — [Chapter 6](#ch-06)
- UI routes — [Chapter 12](#ch-12)
- Activity — [Chapter 12](#ch-12)
- Login page — [Chapter 5](#ch-05)
- PDF running header — [Chapter 6](#ch-06)
- Coforge FY2026 Q1 metadata — [Known data issue](#coforge-fy2026-q1)
- Supporting documents — [Supporting documents](#supporting-documents)
