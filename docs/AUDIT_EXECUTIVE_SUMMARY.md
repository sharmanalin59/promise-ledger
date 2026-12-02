> **Earlier note.** The current system is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). This file is product history or a point-in-time audit. Where it disagrees with the handbook, follow the handbook.

# Technical audit summary

Audit date: 2026-11-30. Sources are the Spring controllers, Flyway V1–V14, JPA entities, and `frontend/src`. Jira text and older guides were not used as evidence. A live PostgreSQL database and a running API process were not queried. Schema conclusions are from the migrations and entities. Endpoint conclusions are from the controllers.

The detailed documents are `BACKEND_API_INVENTORY.md`, `DATABASE_SCHEMA_AUDIT.md`, `STATEMENT_REFERENCE_GAP_ANALYSIS.md`, `ER_DIAGRAM_CURRENT.md`, `ER_DIAGRAM_PROPOSED.md`, `RECONCILIATION_AUDIT.md`, `FRONTEND_API_AUDIT.md`, and `UI_API_MAPPING.md`.

## What exists

Twenty-four HTTP operations are implemented. Four are session lifecycle (`GET /api/auth/csrf`, `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/logout`). The rest require a session. POST and PUT also require the CSRF header.

The product path that is complete is: store a transcript, extract it synchronously, reconcile new statements backward and already extracted later statements forward, write promise events, observations, developments, and updates with statement links, version quarterly promise and company assessments for quarters whose evidence changed, and read the company, the quarter, the promise, and the development. Analyst feedback and assessment overrides are stored beside those rows and do not replace them. Reconciliation runs, scans, and counts are stored and can be read by transcript id or run id.

The React app implements login, company list, company workspace, quarter workspace, promise and development detail, PDF upload, extract, and retry. It uses the company-wide promise endpoint separately from the per-transcript quarter list.

## What is partial

- Promise origin is a copied `source_quote` plus a `CREATED` event link, not a foreign key on `promises`.
- Company development origin is the description text. The statement link is on the first update.
- Promise–development impact stores type and explanation and has no statement id and no revision history. The API omits explanation, confidence, attribution, impact direction, and impact areas.
- Progress observations are many per promise and one promise per observation, with statement links. That matches multiple updates over time. It is not many-to-many, and it does not need to be for the current one-statement decision.
- Historical and closed promises are candidates because retrieval does not filter lifecycle or `EXPIRED`. There is no dedicated expired-promise match.
- Retry is idempotent for ledger rows and not for run rows. Every `POST …/reconcile` inserts a run.
- Assessment versions, reasons, triggers, and company input ids are stored. `trigger_run_id` is not a foreign key. Overrides are not inputs to the next version. `review_status` is always `DRAFT` and is not in the API.
- Legacy `promises.status` remains next to `lifecycle_status` and assessment outcome.
- The UI does not call the reconciliation-run reads or the plain-text transcript POST. Quarter retry does not show run status.

## What is missing

- Company coverage and configuration, user administration, settings, dashboard, and watchlist APIs.
- A statement-reference resource.
- Standalone promise-event and observation resources.
- Annual assessments.
- A scheduled reconciliation mode, an initiator, and a correlation id other than the run id.
- A control that reloads the latest run without inserting one. The GET endpoints do this. The retry button does not.
- Company activity and research-activity feeds.
- An extraction-run table. The id is a UUID column.

No controller inspected for this audit is a stub that returns fixed sample data.

## Schema changes, in proposed form only

Documented in `ER_DIAGRAM_PROPOSED.md`. They are not in the database.

1. Nullable `promises.originating_statement_reference_id`.
2. Nullable `company_developments.originating_statement_reference_id`.
3. Nullable `promise_developments.supporting_statement_reference_id`.
4. Append-only `proposed_promise_development_revisions`.
5. Foreign keys from existing `run_id` and `trigger_run_id` columns to `reconciliation_runs`, ON DELETE SET NULL.

Do not drop derived wording columns as part of that change. Backfill only from existing joins, and write `legacy_migration_notes` when the join is missing. This audit did not count those rows.

## API changes worth making after the schema

1. Return the new origin ids on promise and development reads.
2. Return impact explanation, confidence, attribution, and the supporting statement on `PromiseLink`.
3. Include `review_status` only when it can change.
4. Optional: `GET` latest reconciliation run used by the quarter page, without calling `POST …/reconcile` to refresh.
5. Optional: include withdrawn and closed events on the quarter payload if that screen should show them.

None of these were implemented in this task.

## Suggested implementation order

1. Backfill and add the three nullable statement foreign keys. Readers can keep using copied text when the key is null.
2. Return those ids and the impact fields that are already stored, so the UI can show evidence without a new workflow.
3. Add promise-development revisions only when a later statement must change a link. Until then, surface the current explanation.
4. Teach regeneration to record that analyst overrides were not applied, or to include them as inputs. Do not overwrite assessment rows.
5. Point the quarter page at `GET /api/transcripts/{id}/reconciliation-runs` for history. Leave `POST …/reconcile` as an explicit retry.
6. Dashboard, settings, company activity, and annual assessments wait until a real endpoint exists. The current navigation should not grow a control that calls nothing.
