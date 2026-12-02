> **Earlier note.** The current system is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). This file is product history or a point-in-time audit. Where it disagrees with the handbook, follow the handbook.

# Database schema audit

Source: Flyway `backend/src/main/resources/db/migration/V1__create_schema.sql` through `V14__reconciliation_runs.sql`, compared with the JPA entities in `backend/src/main/java`. A live PostgreSQL database was not queried for this audit. Hibernate is set to `ddl-auto=validate`, so a process that has started against these migrations should match them. This document does not claim a live catalog check.

Identifiers are `CHAR(36)` UUID strings. Timestamps are `TIMESTAMP(6)`. There is no `JSONB` column. The only vector column is `promise_embeddings.embedding vector(768)`. `V6__enable_pgvector.sql` creates the `vector` extension. `V7` also creates `pgcrypto`, used for SHA-256 hashes.

`V2__seed_companies.sql` inserts five companies: KPITTECH, COFORGE, NEWGEN, PERSISTENT, LTIM. There is no later seed.

## Tables

### `companies`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| name | VARCHAR(255) NOT NULL | Unique `uk_companies_name` |
| ticker | VARCHAR(32) NOT NULL | Unique `uk_companies_ticker` |
| created_at, updated_at | TIMESTAMP(6) NOT NULL | Mutable company row |

No extra indexes. Entity `Company` matches.

### `users`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| username | VARCHAR(255) NOT NULL | Unique `uk_users_username` |
| password_hash | VARCHAR(100) NOT NULL | BCrypt |
| created_at, updated_at | TIMESTAMP(6) NOT NULL | |

`V4` does not insert a user. Entity `User` matches. No roles column.

### `transcripts`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| company_id | CHAR(36) NOT NULL | FK `companies(id)`, no ON DELETE |
| fiscal_year | INT NOT NULL | |
| fiscal_quarter | INT NOT NULL | Check 1–4 |
| text | TEXT NOT NULL | |
| created_at, updated_at | TIMESTAMP(6) NOT NULL | |
| content_hash | VARCHAR(64) NOT NULL | V7, SHA-256 of text. Index `idx_transcripts_content_hash` |
| ingestion_status | VARCHAR(20) NOT NULL | V7, `STORED` or `REJECTED` |
| extraction_status | VARCHAR(20) NOT NULL | V5, `NOT_EXTRACTED`, `PENDING`, `EXTRACTED`, `FAILED` |
| extraction_error | TEXT NULL | V5 |

Unique `(company_id, fiscal_year, fiscal_quarter)`. Entity `Transcript` matches these columns.

### `promises`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| transcript_id | CHAR(36) NOT NULL | FK `transcripts(id)`, no ON DELETE |
| statement | TEXT NOT NULL | Current wording, not a statement-reference FK |
| source_quote | TEXT NULL | V3. Copied quote text |
| category | VARCHAR(100) NULL | |
| importance | VARCHAR(20) NOT NULL | `HIGH`, `MEDIUM`, `LOW` |
| progress_percent | DECIMAL(5,2) NULL | 0–100 |
| timeframe | VARCHAR(255) NULL | |
| status | VARCHAR(20) NOT NULL | Legacy: `OPEN`, `DELIVERED`, `PARTIAL`, `MISSED`, `EXPIRED`. Default `OPEN` |
| created_at, updated_at | TIMESTAMP(6) NOT NULL | |
| target, metric, project, segment | VARCHAR(255) NULL | V7 |
| deadline, origin_date | DATE NULL | V7 |
| discovered_at | TIMESTAMP(6) NOT NULL | V7 |
| lifecycle_status | VARCHAR(20) NOT NULL | V7: `OPEN`, `REAFFIRMED`, `REVISED`, `WITHDRAWN`, `CLOSED` |

Index `idx_promises_transcript_id`. There is no `originating_statement_reference_id`. Entity `Promise` matches. `status` and `lifecycle_status` are both stored. Reconciliation updates `lifecycle_status` and `statement`. The legacy `status` check still allows `EXPIRED`, and candidate retrieval does not filter on either column.

### `evidence`

Legacy verification text, not statement references.

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| promise_id | CHAR(36) NOT NULL | FK `promises(id)` ON DELETE CASCADE |
| source_type | VARCHAR(40) NOT NULL | `FINANCIAL_STATEMENT`, `EXCHANGE_FILING`, `INVESTOR_PRESENTATION`, `EARNINGS_CALL` |
| text | TEXT NOT NULL | |
| confidence | DECIMAL(5,4) NULL | 0–1 |
| created_at, updated_at | TIMESTAMP(6) NOT NULL | |

Index `idx_evidence_promise_id`. Entity `Evidence` matches. No writer was found in the current services. The promise detail API still reads it.

### `statement_references`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| source_document_id | CHAR(36) NOT NULL | FK `transcripts(id)` ON DELETE RESTRICT |
| exact_text | TEXT NOT NULL | Check: not blank after trim |
| speaker, speaker_role | VARCHAR(255) NULL | |
| fiscal_year | INT NOT NULL | Copied from the transcript |
| fiscal_quarter | INT NOT NULL | Check 1–4 |
| source_location | VARCHAR(255) NULL | |
| extraction_metadata | TEXT NULL | Not JSON |
| confidence | DECIMAL(5,4) NULL | |
| created_at | TIMESTAMP(6) NOT NULL | No `updated_at` |
| quote_hash | VARCHAR(64) NOT NULL | V8. Trigger fills SHA-256 of `exact_text` when blank |
| attribution | VARCHAR(20) NULL | V8: `REPORTED` or `INFERRED` |
| interpretation | TEXT NULL | V8. Derived, not the quote |
| extraction_run_id | CHAR(36) NULL | V8. No FK. There is no extraction-run table |

Unique index `uk_statement_references_identity` on `(source_document_id, quote_hash, COALESCE(source_location, ''))`. Index `idx_statement_references_source`. Trigger `trg_statement_references_quote_hash`. Entity `StatementReference` matches. Categories are the collection table below, mapped as an element collection.

### `statement_reference_categories`

| Column | Type | Notes |
| --- | --- | --- |
| statement_reference_id | CHAR(36) | PK part, FK CASCADE |
| category | VARCHAR(40) | PK part |

Allowed: `PROMISE_NEW`, `PROMISE_REAFFIRMED`, `PROMISE_REVISED`, `PROMISE_PROGRESS`, `DEVELOPMENT`, `DEVELOPMENT_UPDATE`, `FINANCIAL_FACT`, `OUTLOOK`, `RISK`, `OPPORTUNITY`, `OBSERVATION`.

### `promise_events`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| promise_id | CHAR(36) NOT NULL | FK CASCADE |
| event_type | VARCHAR(32) NOT NULL | `CREATED`, `REAFFIRMED`, `REVISED`, `DEADLINE_EXTENDED`, `WITHDRAWN`, `CLOSED` |
| previous_terms, new_terms, reason | TEXT NULL | Derived wording |
| occurred_at | TIMESTAMP(6) NOT NULL | No `created_at` |

Index `(promise_id, occurred_at)`. Partial unique index `uk_promise_events_one_created` allows one `CREATED` row per promise. `DEADLINE_EXTENDED` is allowed by the check and is not written by a Java class found in this audit. Entity `PromiseEvent` matches. Evidence is the join table, not a column on the event.

### `promise_event_statements`

PK `(promise_event_id, statement_reference_id)`. Event FK CASCADE. Statement FK RESTRICT. This is the supporting-evidence link for events.

### `progress_observations`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| promise_id | CHAR(36) NOT NULL | FK CASCADE. One observation belongs to one promise |
| observed_at | TIMESTAMP(6) NOT NULL | |
| summary | TEXT NOT NULL | For a progress update, the service stores the quote |
| progress_percent | DECIMAL(5,2) NULL | 0–100 |

Index `(promise_id, observed_at)`. No `created_at`. Entity `ProgressObservation` matches, including `@ManyToOne` promise and `@ManyToMany` statements. Multiple rows per promise are allowed. There is no unique constraint that would collapse two observations of the same promise.

### `progress_observation_statements`

PK `(progress_observation_id, statement_reference_id)`. Observation FK CASCADE. Statement FK RESTRICT.

### `promise_assessments`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| promise_id | CHAR(36) NOT NULL | FK CASCADE |
| period_start, period_end | DATE NOT NULL | `period_end >= period_start` |
| status | VARCHAR(40) NOT NULL | Progress. No database check. Java allows `ON_TRACK`, `AT_RISK`, `BEHIND`, `INSUFFICIENT_EVIDENCE` |
| explanation | TEXT NOT NULL | |
| confidence | DECIMAL(5,4) NULL | |
| uncertainty | TEXT NULL | |
| version | INT NOT NULL | `>= 1`. Unique with promise and period |
| generated_at | TIMESTAMP(6) NOT NULL | |
| lifecycle_status | VARCHAR(20) NOT NULL | V11: `ACTIVE`, `WITHDRAWN`, `CLOSED` |
| outcome | VARCHAR(40) NOT NULL | V11: `ACHIEVED`, `PARTIALLY_ACHIEVED`, `MISSED`, `UNDETERMINED` |
| interpretation | TEXT NULL | V11 |
| attribution | VARCHAR(30) NULL | V11: `REPORTED`, `EVIDENCE`, `INFERRED` |
| run_key | VARCHAR(64) NOT NULL | V11. Unique with promise and period |
| regeneration_reason | TEXT NULL | V14 |
| trigger_transcript_id | CHAR(36) NULL | V14 FK `transcripts` ON DELETE SET NULL |
| trigger_run_id | CHAR(36) NULL | V14. No FK |
| superseded_version | INT NULL | V14 |

Unique `uk_promise_assessments_version` and `uk_promise_assessments_run`. Index `(promise_id, period_start, version)`. Entity `PromisePeriodAssessment` matches. New versions are inserted. The service does not update an existing version’s text.

### `promise_assessment_statements`

PK `(promise_assessment_id, statement_reference_id)`. Assessment FK CASCADE. Statement FK RESTRICT.

### `company_developments`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| company_id | CHAR(36) NOT NULL | FK RESTRICT |
| development_type | VARCHAR(100) NOT NULL | No check |
| status | VARCHAR(20) NOT NULL | `OPEN`, `ONGOING`, `RESOLVED`, `WITHDRAWN` |
| impact_direction | VARCHAR(20) NULL | `POSITIVE`, `NEGATIVE`, `MIXED`, `UNKNOWN` |
| impact_areas | TEXT NULL | Not JSON |
| event_date, first_reported_date | DATE NULL | |
| description | TEXT NOT NULL | Free text. For new rows the service copies the quote |
| created_at, updated_at | TIMESTAMP(6) NOT NULL | |
| attribution | VARCHAR(30) NULL | V10: `REPORTED`, `EVIDENCE`, `INFERRED` |

Index `(company_id, status)`. No statement-reference FK. Entity `CompanyDevelopment` matches.

### `development_updates`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| development_id | CHAR(36) NOT NULL | FK CASCADE |
| reported_at | TIMESTAMP(6) NOT NULL | Column is timestamp; API formats a date |
| summary | TEXT NOT NULL | |
| attribution | VARCHAR(30) NULL | V10 |

Index `(development_id, reported_at)`. Entity `DevelopmentUpdate` matches. Evidence is the join table.

### `development_update_statements`

PK `(development_update_id, statement_reference_id)`. Update FK CASCADE. Statement FK RESTRICT.

### `promise_developments`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| promise_id | CHAR(36) NOT NULL | FK CASCADE |
| development_id | CHAR(36) NOT NULL | FK CASCADE |
| relationship_type | VARCHAR(20) NOT NULL | `AFFECTS`, `ENABLES`, `BLOCKS`, `CONTRADICTS` |
| explanation | TEXT NULL | |
| confidence | DECIMAL(5,4) NULL | |
| attribution | VARCHAR(30) NULL | V10 |

Unique `(promise_id, development_id, relationship_type)`. No statement-reference column and no history table. Entity `PromiseDevelopment` matches. A later decision cannot insert a second row of the same type for the same pair. There is no revision row when the explanation changes. The service path found in this audit inserts the link. It does not update an existing link’s explanation.

### `company_assessments`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| company_id | CHAR(36) NOT NULL | FK RESTRICT |
| assessment_type | VARCHAR(40) NOT NULL | No check. Java writes `QUARTERLY` |
| period_start, period_end | DATE NOT NULL | |
| generated_at | TIMESTAMP(6) NOT NULL | |
| version | INT NOT NULL | Unique with company, type, and period |
| summary, business_direction, key_changes, inferred_meaning, risks, opportunities | TEXT | `summary` required |
| review_status | VARCHAR(20) NOT NULL | No check. Java writes `DRAFT`. Not on `AssessmentView` |
| run_key | VARCHAR(64) NOT NULL | V12. Unique with company, type, and period |
| regeneration_reason | TEXT NULL | V14 |
| trigger_transcript_id | CHAR(36) NULL | V14 FK ON DELETE SET NULL |
| trigger_run_id | CHAR(36) NULL | V14. No FK |
| superseded_version | INT NULL | V14 |

Index `(company_id, assessment_type, period_start, version)`. Entity `CompanyAssessment` matches.

### `company_assessment_inputs`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| company_assessment_id | CHAR(36) NOT NULL | FK CASCADE |
| input_type | VARCHAR(40) NOT NULL | `DEVELOPMENT`, `DEVELOPMENT_UPDATE`, `PROMISE`, `PROMISE_EVENT`, `PROGRESS_OBSERVATION`, `PROMISE_ASSESSMENT`, `STATEMENT`, `EVIDENCE` |
| input_id | CHAR(36) NOT NULL | No FK. The id may point at any of those tables |

Unique `(company_assessment_id, input_type, input_id)`. Entity `CompanyAssessmentInput` matches. Because `input_id` is not a foreign key, a deleted target would leave a dangling id. Statement and promise deletes are restricted or cascaded from their parents, so this is a documentation gap rather than a proven orphan in current code.

### `promise_embeddings`

| Column | Type | Notes |
| --- | --- | --- |
| promise_id | CHAR(36) PK | FK CASCADE |
| embedding | vector(768) NOT NULL | HNSW cosine index `idx_promise_embeddings_hnsw` |
| model | VARCHAR(100) NOT NULL | |
| content_hash | VARCHAR(64) NOT NULL | |
| updated_at | TIMESTAMP(6) NOT NULL | |

Entity stores the vector. Tests set `embeddings.enabled=false`. With embeddings off, retrieval mode is `STRUCTURED`.

### `promise_reconciliations`

One row per statement (`uk_promise_reconciliations_statement`).

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| statement_reference_id | CHAR(36) NOT NULL | FK CASCADE |
| outcome | VARCHAR(40) NOT NULL | `NEW_PROMISE`, `SAME_PROMISE_OR_REAFFIRMATION`, `REVISED_PROMISE`, `PROGRESS_UPDATE`, `CONTRADICTION`, `WITHDRAWAL_OR_CLOSURE`, `UNRELATED`, `REVIEW_REQUIRED` |
| promise_id | CHAR(36) NULL | FK ON DELETE SET NULL |
| retrieval_mode | VARCHAR(20) NOT NULL | `STRUCTURED`, `SEMANTIC`, `HYBRID` |
| candidate_count | INT NOT NULL | |
| reason | TEXT NULL | |
| run_id | CHAR(36) NULL | No FK to `reconciliation_runs` |
| created_at | TIMESTAMP(6) NOT NULL | No `updated_at` |

Index on `promise_id`. Entity `PromiseReconciliation` matches.

### `development_reconciliations`

One row per statement.

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| statement_reference_id | CHAR(36) NOT NULL | FK CASCADE |
| outcome | VARCHAR(40) NOT NULL | `NEW_DEVELOPMENT`, `UPDATE`, `RESOLUTION`, `UNRELATED`, `REVIEW_REQUIRED` |
| development_id | CHAR(36) NULL | FK ON DELETE SET NULL |
| attribution | VARCHAR(30) NULL | |
| candidate_count | INT NOT NULL | |
| reason | TEXT NULL | |
| run_id | CHAR(36) NULL | No FK |
| created_at | TIMESTAMP(6) NOT NULL | |

Index on `development_id`. Entity `DevelopmentReconciliation` matches. There is no `CONTRADICTION` outcome on this table. Promise reconciliation has that outcome.

### `reconciliation_runs`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| company_id | CHAR(36) NOT NULL | FK `companies`, no ON DELETE |
| transcript_id | CHAR(36) NOT NULL | FK `transcripts` ON DELETE CASCADE |
| extraction_run_id | CHAR(36) NULL | No FK. Null on retry |
| fiscal_year, fiscal_quarter | INT | Quarter check 1–4 |
| trigger_reason | VARCHAR(40) NOT NULL | `TRANSCRIPT_EXTRACTED` or `RETRY` |
| status | VARCHAR(20) NOT NULL | `RUNNING`, `COMPLETED`, `FAILED` |
| error_detail | TEXT NULL | |
| started_at | TIMESTAMP(6) NOT NULL | |
| finished_at | TIMESTAMP(6) NULL | |
| statements_considered, candidates_retrieved, accepted_count, unrelated_count, uncertain_count, created_count, skipped_count, failure_count | INT NOT NULL | |

Indexes `(transcript_id, started_at)` and `(company_id, started_at)`. Entity `ReconciliationRun` uses plain UUID columns for company, transcript, and extraction run. The SQL foreign keys are not mapped as `@ManyToOne`. Column names match.

There is no user id, no scheduled-versus-manual flag beyond `trigger_reason`, and no correlation id separate from `id`.

### `reconciliation_run_scans`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| run_id | CHAR(36) NOT NULL | FK `reconciliation_runs` ON DELETE CASCADE |
| direction | VARCHAR(10) NOT NULL | `BACKWARD` or `FORWARD` |
| transcript_id | CHAR(36) NOT NULL | FK `transcripts` ON DELETE CASCADE |
| fiscal_year, fiscal_quarter | INT NOT NULL | |

Unique `(run_id, direction, transcript_id)`. Index `(run_id, direction)`. Entity `ReconciliationRunScan` matches. A forward scan names a later transcript that was examined. It does not list every statement id. Statement decisions are the reconciliation rows with that `run_id`.

### `analyst_feedback`

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| user_id | CHAR(36) NOT NULL | FK CASCADE |
| entity_type | VARCHAR(40) NOT NULL | `PROMISE`, `COMPANY_DEVELOPMENT`, `PROMISE_ASSESSMENT`, `COMPANY_ASSESSMENT` |
| entity_id | CHAR(36) NOT NULL | No FK |
| feedback_type | VARCHAR(40) NOT NULL | `DISAGREEMENT`, `CORRECTION`, `ADDITIONAL_CONTEXT`, `APPROVAL` |
| body | TEXT NOT NULL | |
| source | VARCHAR(20) NOT NULL | Check allows only `ANALYST` |
| created_at, updated_at | TIMESTAMP(6) NOT NULL | `updated_at` changes on PUT |

Index `(user_id, entity_type, entity_id)`. Entity `AnalystFeedback` matches. `entity_id` can dangle if the target is deleted. Promise and development deletes are not exposed as APIs.

### `assessment_overrides`

Append-only. No `updated_at`.

| Column | Type | Notes |
| --- | --- | --- |
| id | CHAR(36) PK | |
| user_id | CHAR(36) NOT NULL | FK CASCADE |
| target_type | VARCHAR(40) NOT NULL | `PROMISE_ASSESSMENT` or `COMPANY_ASSESSMENT` |
| target_id | CHAR(36) NOT NULL | No FK |
| note | TEXT NULL | |
| progress | VARCHAR(40) NULL | Promise override |
| outcome | VARCHAR(40) NULL | Promise override |
| lifecycle_status | VARCHAR(20) NULL | Promise override |
| summary, business_direction, key_changes, risks, opportunities | TEXT NULL | Company override |
| source | VARCHAR(20) NOT NULL | Only `ANALYST` |
| created_at | TIMESTAMP(6) NOT NULL | |

Checks match the Java enums. Index `(target_type, target_id, created_at)`. Entity `AssessmentOverride` matches. Nothing in the assessment services reads this table when building a new version.

### `legacy_migration_notes`

`id`, `entity_type`, `entity_id`, `note`. Index `(entity_type, entity_id)`. No foreign key. Written by V7 and V8 for facts that could not be copied. No JPA entity was found, and no API reads it.

## Entity and migration differences

Mapped columns agree with the migrations for the entities that exist. The differences are structural, not a renamed column:

- `reconciliation_runs.company_id`, `transcript_id`, and `extraction_run_id` are scalar columns in JPA. The first two have SQL foreign keys. `extraction_run_id` does not.
- `promise_reconciliations.run_id`, `development_reconciliations.run_id`, and both assessment `trigger_run_id` columns are not foreign keys, so a run delete does not update or remove those pointers. Deleting a transcript cascades the run and its scans. It does not cascade those `run_id` values. Statement-reference deletes do cascade the reconciliation decision rows.
- `company_assessment_inputs.input_id`, `analyst_feedback.entity_id`, and `assessment_overrides.target_id` are untyped ids.
- `company_assessments.review_status` and `promise_assessments.status` have no check constraints. The allowed sets live in Java.
- `company_assessments.assessment_type` has no check. Only `QUARTERLY` is written.
- `legacy_migration_notes` and the quote-hash trigger have no JPA mapping. That is consistent with SQL-owned behavior.
- `PromiseDetailResponse.speaker` is not a column.

## Duplicated source text

These fields repeat `statement_references.exact_text` or an interpreted wording:

| Stored text | Role |
| --- | --- |
| `promises.statement` | Current interpreted promise wording. Revisions replace it. Worth keeping. |
| `promises.source_quote` | Copy of the originating quote. Redundant once a `CREATED` event links a statement reference. Still the only quote on promises that never received that link. |
| `promise_events.previous_terms` and `new_terms` | Interpreted before and after. Worth keeping. |
| `progress_observations.summary` | For progress updates, the exact quote again. The join table is the evidence link. |
| `company_developments.description` | Exact quote for a new development, then the current description. No direct statement FK. |
| `development_updates.summary` | Exact quote again, plus the join to the statement. |
| Assessment `explanation`, `summary`, and related text | Interpreted. Not source quotes. Worth keeping. |

`transcripts.text` is the document. Statement `exact_text` must occur in that document. That duplication is the point of the evidence model.

## Relationships that are present

- Transcript to statements, restricted.
- Event, observation, assessment, and development update to statements, many-to-many join tables.
- Observation to exactly one promise.
- Development to company, and updates to a development.
- Promise to development through `promise_developments`, with a type and an explanation.
- Assessment versions, run keys, regeneration reason, trigger transcript, and superseded version.
- Company assessment inputs as typed ids.
- Analyst feedback and append-only overrides.
- Reconciliation run, scans, and one decision row per statement per side (promise and development).

## Relationships that are absent

- Promise to its originating statement reference.
- Company development to a statement reference. The link is only on the update.
- Promise–development link to a statement reference, and any correction history of that link.
- Foreign keys from run ids stored on decisions and assessments.
- A many-to-many between promises and observations. The schema is many observations to one promise.
- An extraction-run table. The id is a UUID on the statement and, after extraction, on the reconciliation run.

`map_legacy_promises()` in V7 copies a non-blank `source_quote` into `statement_references` using the promise id as the statement id, and records gaps in `legacy_migration_notes`. That function is migration support. It is not a runtime API.
