# Database and API

Supporting notes. Current table names, including the V15 renames, are in [PROMISE_LEDGER_HANDBOOK.md](PROMISE_LEDGER_HANDBOOK.md) Chapters 15 and 16.

Schema source is Flyway `backend/src/main/resources/db/migration`. Hibernate does not create tables. Column-level domain rules are also described in [docs/08_DOMAIN_SCHEMA.md](../08_DOMAIN_SCHEMA.md).

Ids are `CHAR(36)` text UUIDs. Timestamps are `TIMESTAMP` in UTC (`hibernate.jdbc.time_zone=UTC`).

## Tables

| Group | Tables | Added |
| --- | --- | --- |
| Core | `companies`, `transcripts`, `promises`, `evidence`, `users` | V1–V5 |
| Statements and history | `statement_references`, `statement_reference_categories`, `promise_events`, `promise_event_statements`, `progress_observations`, `progress_observation_statements`, `legacy_migration_notes` | V7–V8 |
| Developments | `company_developments`, `development_updates`, `development_update_statements`, `promise_developments` | V7, attribution checks in V10 |
| Reconciliation | `promise_embeddings`, `promise_reconciliations`, `development_reconciliations` | V9–V10 |
| Assessments | `promise_assessments`, `promise_assessment_statements`, `company_assessments`, `company_assessment_inputs` | V7, detail in V11–V12 |
| Analyst | `analyst_feedback`, `assessment_overrides` | V13 |

`transcripts` is the source document. There is no `source_documents` table. SCRUM-42 used that name for the concept.

`evidence` remains from the first schema. Current extraction writes `statement_references`, events, and observations. It does not insert `evidence` rows. Promise assessment still reads `evidence` if a row is there.

`promises.status` is the legacy fulfillment check (`OPEN`, `DELIVERED`, `PARTIAL`, `MISSED`, `EXPIRED`). `promises.lifecycle_status` is separate (`OPEN`, `REAFFIRMED`, `REVISED`, `WITHDRAWN`, `CLOSED`). An assessment has its own lifecycle (`ACTIVE`, `WITHDRAWN`, `CLOSED`). Do not write `ACTIVE` onto a promise.

`promise_events.event_type` allows `DEADLINE_EXTENDED`. No Java class assigns that value. A date change is stored as `REVISED` when the classifier returns `REVISED_PROMISE`.

## Uniqueness and idempotency

| Rule | Effect |
| --- | --- |
| `uk_transcripts_company_period` | One transcript per company, year, and quarter. Second submit is 409 |
| `uk_statement_references_identity` | Same transcript, stripped-quote hash, and source location is one statement |
| `uk_promise_reconciliations_statement` | A statement is reconciled once |
| `uk_development_reconciliations_statement` | A development statement is reconciled once |
| `uk_promise_events_one_created` | One `CREATED` event per promise |
| `uk_promise_assessments_version` | One version number per promise and period |
| `uk_promise_assessments_run` | Same promise, period, and `run_key` does not insert another row |
| `uk_company_assessments_version` | One version per company, type, and period |
| `uk_company_assessments_run` | Same company, type, period, and `run_key` does not insert another row |
| `uk_users_username` | One account name |
| `uk_companies_ticker` | One ticker |

`transcripts.content_hash` is indexed and is not unique.

`promise_embeddings.embedding` is `vector(768)`. The HNSW index uses cosine distance. Changing `EMBEDDINGS_DIMENSIONS` without a new migration will fail validation.

Deletes: promise delete cascades events, observations, and assessments. Statement references restrict delete while cited. Development delete cascades updates. Company delete is restricted.

## API

Every route except login and CSRF requires a session cookie. Mutating routes also require `X-XSRF-TOKEN`. Responses that fail validation use `application/problem+json`.

| Method | Path | Body / query | Result |
| --- | --- | --- | --- |
| `GET` | `/api/auth/csrf` | none | `{ token, headerName }`. Public |
| `POST` | `/api/auth/login` | `{ username, password }` | Username. Sets `JSESSIONID`. Public |
| `GET` | `/api/auth/me` | none | Current username, or 401 |
| `POST` | `/api/auth/logout` | none | 204. Clears session cookies |
| `GET` | `/api/companies` | none | Five companies |
| `GET` | `/api/companies/{companyId}` | none | Company, transcripts, promises attached to those transcripts |
| `GET` | `/api/companies/{companyId}/developments` | none | Developments, updates, promise links. Empty promise list is valid |
| `GET` | `/api/companies/{companyId}/assessments` | none | `QUARTERLY` only. `insufficientEvidence` when the summary is the sparse sentence |
| `POST` | `/api/transcripts` | `{ companyTicker, fiscalYear, fiscalQuarter, text }` | 201 transcript. Year 2000–2100. Quarter 1–4 |
| `POST` | `/api/transcripts/pdf` | multipart `file` plus ticker, year, quarter | 201. 400 when the file is missing, not a PDF, over 10 MB, unreadable, or has no extractable text |
| `GET` | `/api/transcripts/{id}` | none | Transcript, status, promises from extraction's `promises` array |
| `POST` | `/api/transcripts/{id}/extract` | none | 200 after save. Follow-up stage failures stay 200. 409 if already extracted or pending. 502, 503, or 504 as in the extraction workflow |
| `GET` | `/api/promises/{promiseId}` | none | Statement, legacy status, lifecycle, events, observations, assessments, quotes |
| `POST` | `/api/feedback` | `{ entityType, entityId, feedbackType, body }` | 200 author's row. No `@ResponseStatus`, so this is not 201 |
| `GET` | `/api/feedback` | `entityType`, `entityId` | Only the caller's rows |
| `PUT` | `/api/feedback/{feedbackId}` | `{ feedbackType, body }` | Author only. Other users get 404 |
| `POST` | `/api/assessment-overrides` | target type, target id, note and the structured fields for that target | 200. Does not change the AI row |
| `GET` | `/api/assessment-overrides` | `targetType`, `targetId` | All authors, oldest first |

There is no HTTP endpoint that runs reconciliation or assessment on its own. They run inside extract. There is no endpoint for half-year or annual generation.

## Gaps

- Jira still says To Do for SCRUM-40–50. The routes above are in the controllers regardless.
- `GET /api/companies/{id}` does not include developments or assessments. The UI calls the two extra routes.
- An API process started before those routes were added answers with "No static resource api/companies/{id}/developments". Restart it.
- `DEADLINE_EXTENDED` is a legal event type and is never written.
- New extraction does not fill `evidence`.
- Company assessment risks and opportunities are two columns. SCRUM-47 described one combined field.
