# Domain schema

Supporting domain note. Where a name here disagrees with the code, follow [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). In particular, progress is stored in `promise_progress`, updates in `company_development_updates`, and promise-to-promise types are `DEPENDS_ON`, `ENABLES`, `BLOCKS`, `CONTRIBUTES_TO`, and `PREREQUISITE_FOR`.

PostgreSQL holds one schema. The transcript remains the source document. New tables separate quotes, commitment lifecycle, progress, company developments, and assessments. The existing read API still uses `promises.status`, `promises.statement`, and `promises.source_quote`.

## Relationships

- A company has many transcripts. A transcript is the source document: company, fiscal period, text, SHA-256 `content_hash`, and `ingestion_status` (`STORED` or `REJECTED`). Extraction status stays a separate column.
- A statement reference is an immutable quote. It points at one transcript. Exact text is not updated. The same transcript, quote hash, and source location identify one reference, so a later extraction retry does not insert a second row. Speaker, role, source location, confidence, attribution (`REPORTED` or `INFERRED`), interpretation, and extraction run are stored only when a later step supplies them. Categories are separate rows, so one quote can carry more than one meaning. An interpretation is never stored as the exact quote.
- A promise belongs to one transcript. It keeps the legacy fulfillment `status`. Lifecycle is separate: `OPEN`, `REAFFIRMED`, `REVISED`, `WITHDRAWN`, `CLOSED`. Target, metric, project, segment, deadline, and origin date are optional.
- A promise has many promise events, progress observations, and promise assessments.
- Promise events record `CREATED`, `REAFFIRMED`, `REVISED`, `DEADLINE_EXTENDED`, `WITHDRAWN`, or `CLOSED`, with optional previous and new term text and a reason.
- A progress observation is a fact about progress. It is not a lifecycle event.
- A promise assessment is one version for one period. A company assessment is a different table. Its `assessment_type` is plain text so a later type does not need a new table. The first generator is expected to write `QUARTERLY` only.
- A company development stands on its own. It has many development updates. An update may cite many statement references.
- A promise and a development may be linked more than once when the relationship type differs: `AFFECTS`, `ENABLES`, `BLOCKS`, or `CONTRADICTS`.
- Statement references attach through `promise_event_statements`, `progress_observation_statements`, `promise_assessment_statements`, and `development_update_statements`. Each pair is a real foreign key. Deleting a quoted statement is refused while a link exists. Deleting a promise removes its events, observations, and assessments. Deleting a development removes its updates.

Assessments are never overwritten. The unique key includes `version`.

## Legacy migration

Flyway `V7` maps rows that already exist.

- Transcript text is hashed. `ingestion_status` is `STORED` because the row is already saved.
- A non-blank `source_quote` becomes one statement reference. Speaker and source location stay null.
- An empty `source_quote` does not become a statement reference.
- Every promise gets one `CREATED` event whose new terms are the stored statement, importance, and timeframe. There is no invented earlier revision.
- `timeframe` stays text. `deadline` stays null. The old value is not parsed into a date.
- A non-null `progress_percent` becomes one progress observation with no quote attached. A null percent becomes no observation.
- Legacy fulfillment status stays on `promises.status`. No promise assessment is created from it. Explanation, confidence, period, and version were not stored.
- `discovered_at` is the promise `created_at`. `lifecycle_status` is `OPEN`. `origin_date` stays null.
- Each of these choices is written to `legacy_migration_notes` for that row.

Company developments, development updates, and both assessment tables start empty.

## Reconciliation

A promise-related statement reference is compared with promises from the same company. Structured search uses the company and overlapping terms, project, segment, category, metric, or target. It does not reject a promise because the target date changed. Embeddings are a second candidate list. The configured model is `gemini-embedding-001` and the stored vector has 768 dimensions. Change `EMBEDDINGS_DIMENSIONS` only together with a migration of `promise_embeddings`. The distance orders candidates. It is not stored as a probability and it does not decide the outcome.

The classifier may return `NEW_PROMISE`, `SAME_PROMISE_OR_REAFFIRMATION`, `REVISED_PROMISE`, `PROGRESS_UPDATE`, `CONTRADICTION`, `WITHDRAWAL_OR_CLOSURE`, `UNRELATED`, or `REVIEW_REQUIRED`. A revision keeps the previous wording on the promise event. An uncertain or contradictory result does not rewrite the commitment. The same statement reference is reconciled once. If embeddings fail, the statement reference remains and structured search still runs.

A statement categorized `DEVELOPMENT` or `DEVELOPMENT_UPDATE` is reconciled separately, against company developments for the same company. A development does not need a promise. The classifier may return `NEW_DEVELOPMENT`, `UPDATE`, `RESOLUTION`, `UNRELATED`, or `REVIEW_REQUIRED`. Each accepted quote becomes its own development update, linked to that statement reference, and later quarters stay in order. A resolution marks the development `RESOLVED` and keeps the earlier updates. Silence in a later quarter does not resolve it. An uncertain match is stored as a decision and does not create or change a development. The same statement is reconciled once.

Impact direction and impact areas are stored only when management reported them. An inferred impact is left empty. Attribution on the development, the update, and an optional promise link is `REPORTED`, `EVIDENCE`, or `INFERRED`, so a management statement, a quote-supported relationship, and an AI inference stay distinct. A promise link is optional and uses `AFFECTS`, `ENABLES`, `BLOCKS`, or `CONTRADICTS` only for a promise that was actually supplied.

A quarterly promise assessment is one version for one period. It keeps lifecycle (`ACTIVE`, `WITHDRAWN`, or `CLOSED`), progress (`ON_TRACK`, `AT_RISK`, `BEHIND`, or `INSUFFICIENT_EVIDENCE`), and outcome (`ACHIEVED`, `PARTIALLY_ACHIEVED`, `MISSED`, or `UNDETERMINED`) apart. The judgement uses the promise's events, progress observations, evidence, and earlier assessments, not only the latest transcript. A missing update is not a miss. `MISSED` is stored only when a supplied statement reference supports it. The explanation and interpretation are not copies of a quote. Re-running the same evidence returns the existing row. A changed history adds a new version and leaves the earlier version in place.

A quarterly company assessment is one version for one company and period. The same table stores the assessment type, so a later half-year, nine-month, or annual window does not need a new table. This generator writes `QUARTERLY` only. It reads developments, promise history, promise assessments, and source statements for the quarter, and it compares those records with the previous quarterly assessment. The summary is not a copy of a quote or of the previous summary. Inferred meaning stays in its own column. Risks and opportunities stay in their own columns. A new run with the same inputs returns the existing row. A changed input adds a version and records the input ids. A quarter without those records is stored as sparse evidence and does not invent a direction, a cause, or a financial impact.

An authenticated analyst can attach private feedback to a promise, a company development, a promise assessment, or a company assessment. Feedback stays with its author and is labelled analyst-provided context. It is not a company fact and it is not sent to the model. A promise assessment or a company assessment can also receive an explicit override. The override stores the analyst, the time, and the replacement text or structured values. The original AI row is left as generated. A later AI version is a new assessment row and does not inherit an earlier override.

## Local checks

From a clean checkout, start Docker and run `backend\mvnw.cmd test`. The tests start their own PostgreSQL 16 database with the pgvector extension through Testcontainers and apply every Flyway migration to that empty database. Language-model and embedding calls are stubbed, so the suite does not need a live provider key.

The running application uses the same PostgreSQL database. `docker compose up -d --wait` from the repository root starts it, and `backend\mvnw.cmd spring-boot:run` applies the migrations. An old MySQL volume is not the application database. The README describes the one-time export and import if those rows still need to be copied.

## Limits kept by the MVP

The application is one monolith with username and password sessions. It covers five companies. It does not add OAuth, roles, payments, or a second service. Embeddings only rank promise candidates. They do not decide that two statements are the same promise. A quarter with no progress record is insufficient evidence, not a miss. A later quarter that says nothing about a development does not resolve it. Only quarterly assessments are generated. Half-year, nine-month, annual, and long-term windows can use the same assessment table later. Analyst feedback is not added to model prompts.
