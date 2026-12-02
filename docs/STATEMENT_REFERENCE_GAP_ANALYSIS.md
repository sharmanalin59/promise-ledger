> **Earlier note.** The current system is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). This file is product history or a point-in-time audit. Where it disagrees with the handbook, follow the handbook.

# Statement reference gap analysis

Source: JPA entities, Flyway V1–V14, and the reconciliation and assessment services. A live database was not queried, so row counts and how many legacy promises lack a `CREATED` statement link were not measured. V7 defines `map_legacy_promises()` for that backfill. Whether it was executed is recorded only in a database this audit did not open.

Interpreted fields (`statement`, `previous_terms`, `new_terms`, assessment prose, `interpretation`) should stay. They are not source evidence. The gaps below are missing links from a business record to `statement_references`, or missing history of a link.

## Promise and its originating statement

**Current.** `promises` has `statement` and nullable `source_quote`. It has no foreign key to `statement_references`. A new promise also inserts a `CREATED` `promise_events` row and a `promise_event_statements` row for the source statement. That join is the only structural link. `source_quote` repeats `exact_text`.

**Gap.** The originating evidence is indirect. A promise with a quote and no `CREATED` link cannot be traced except by comparing text. `PromiseDetailResponse` returns both the copied quote and event quotes, so the API can show the quote twice.

**Recommendation.** Add nullable `promises.originating_statement_reference_id`, foreign key to `statement_references` ON DELETE RESTRICT. Keep `statement` as the current wording. Keep `source_quote` until the backfill is verified, then treat it as a denormalized copy rather than the source of truth.

**Backfill.** For each promise, use the statement on its single `CREATED` event. If that event is missing and `source_quote` is not blank, reuse the statement row V7 inserted with the same id as the promise when that row exists. Leave the column null and insert a `legacy_migration_notes` row when neither link exists. Do not invent a quote.

**Affected.** Table `promises`. Entity `Promise`. `ReconciliationService` when it creates a promise. `PromiseQueryService` can prefer the linked statement over `source_quote`. No new endpoint is required for the column to be useful. `GET /api/promises/{id}` already returns event quotes.

## Promise events

**Current.** Implemented. `promise_event_statements` is a many-to-many between an event and statement references. One `CREATED` event per promise is enforced. Event types include `DEADLINE_EXTENDED`, which no current Java writer uses.

**Gap.** None for the evidence link. `occurred_at` is the write time or the period start, not a column taken from the transcript. The statement’s fiscal period is the reporting period. That split is intentional and should stay visible.

**Recommendation.** No new table. Writers of `REVISED`, `REAFFIRMED`, `WITHDRAWN`, and `CLOSED` should keep attaching the statement that caused the event. Do not drop `previous_terms` or `new_terms`.

## Progress observations

**Current.** A promise has many `progress_observations`. Each observation has one `promise_id`. Supporting quotes are many-to-many through `progress_observation_statements`. Nothing in the schema stops a second observation for the same promise at a later time. Retry does not insert a second observation for the same statement, because `promise_reconciliations.statement_reference_id` is unique and a `PROGRESS_UPDATE` row is not deleted by `releaseUnlinked`.

The summary stored for a progress update is the quote text. That is a copy. The join is the evidence.

**Many-to-many promise to observation.** Not modelled, and not required by the current classifier. One statement is reconciled once and names one `promiseId`. Two promises affected by one sentence become two observations only if two statements are extracted. Sharing one observation row across promises would need a new join and a change to that one-decision rule. The current one-to-many matches “many updates over time for one promise”.

**Gap.** `progress_percent` can be stored and is not set by the reconciliation path found in this audit. Observations have no independent correction history. Changing an observation means a new statement and a new row, or a database edit. Analyst feedback can target the promise, not the observation (`entity_type` has no `PROGRESS_OBSERVATION`).

**Recommendation.** Keep the one-to-many. Keep the statement join. Add `PROGRESS_OBSERVATION` to feedback’s allowed entity types if analysts must correct one update without a new transcript. Do not replace `summary` until readers use the joined quote. No backfill of the join is defined beyond what reconciliation already writes. Legacy observations without a join, if any, need a note in `legacy_migration_notes` rather than a guessed statement.

## Company developments

**Current.** `company_developments.description` is free text. For a `NEW_DEVELOPMENT` outcome the service sets the description to the quote and inserts one `development_updates` row whose `development_update_statements` row points at the statement. Later `UPDATE` and `RESOLUTION` outcomes add more update rows with their own statement links. The development row itself has no statement foreign key.

Retrieval searches `description ILIKE`, so the copied text is also the match key.

**Gap.** The development’s source evidence is only reachable through updates. A development whose first update was not linked, or a row created outside reconciliation, has a description and no evidence. `impact_direction` and `impact_areas` are on the development and are not tied to a statement. The development API does not return those impact fields.

**Recommendation.** Add `company_development_statements (development_id, statement_reference_id, role)` with `role` `ORIGIN` or `UPDATE`. Keep `description` as the current description. Point `ORIGIN` at the same statement as the first update. Alternatively, a single nullable `originating_statement_reference_id` is enough for the origin and leaves later evidence on `development_update_statements`. Prefer the single column unless a development must record several origin quotes.

**Backfill.** For each development, set the origin from the earliest update that has a statement link. If none exists, leave it null and write a legacy note. Do not parse `description` into a new statement.

**Affected.** New column or table. `DevelopmentReconciliationService` on `NEW_DEVELOPMENT`. `CompanyHistoryService.DevelopmentView` should expose the origin id. `GET /api/companies/{id}/developments` and the development detail route.

## Development-to-promise impacts

**Current.** `promise_developments` stores `relationship_type`, `explanation`, `confidence`, and `attribution`. Unique on `(promise_id, development_id, relationship_type)`. The development reconciliation decision can supply a promise id, and the service inserts this row. There is no statement id on the link and no second table of corrections. A repeated type for the same pair does not create history. The unique key rejects a duplicate insert.

Analyst feedback can target `COMPANY_DEVELOPMENT`, not the link.

**Gap.** The impact is an assertion without its own evidence row. The explanation is reasoned text, which is useful, and it is not attached to the quote that justified it. There is no correction history. The API returns `id`, `statement`, and `relationshipType` only. Explanation, confidence, and attribution are stored and not shown on `PromiseLink`.

**Recommendation.** Add `promise_development_statements (promise_development_id, statement_reference_id)`. Keep explanation, confidence, and attribution. For corrections, add append-only `promise_development_revisions (id, promise_development_id, relationship_type, explanation, statement_reference_id, created_at)` written when a later statement changes the relationship, instead of overwriting the current row in silence. If a full revision table is more than the next change should carry, at least store the supporting statement id on `promise_developments` and stop dropping explanation from `PromiseLink`.

**Backfill.** Set the statement id from the development reconciliation row that created the link, matching `development_id` and `run` is not reliable because `run_id` has no foreign key and one run can touch many statements. Match the update statement whose development id equals the link and whose reconciliation outcome is `NEW_DEVELOPMENT` or `UPDATE` with a non-null promise id. Where that match is ambiguous, leave the column null and record a note.

**Affected.** `promise_developments`, `DevelopmentReconciliationService`, `CompanyHistoryService.PromiseLink`, development APIs.

## Promise outcomes, assessments, scope, versions, overrides

**Current.**

- Promise quarterly state is a new `promise_assessments` row. `version` increases. `run_key` skips an unchanged generation. `status` is progress. `outcome` is `ACHIEVED`, `PARTIALLY_ACHIEVED`, `MISSED`, or `UNDETERMINED`. `INSUFFICIENT_EVIDENCE` forces `UNDETERMINED` in Java. Evidence statements are `promise_assessment_statements`.
- `regeneration_reason`, `trigger_transcript_id`, `trigger_run_id`, and `superseded_version` exist from V14. `trigger_run_id` is not a foreign key.
- Company assessments are the same shape for versions and triggers. Scope is `company_assessment_inputs` (`input_type`, `input_id`). `review_status` is stored as `DRAFT` and is not in the API.
- `assessment_overrides` are append-only and do not update the assessment. Promise overrides carry progress, outcome, and lifecycle. Company overrides carry summary and the narrative fields. The assessment services do not read overrides when they regenerate.
- `GET /api/promises/{id}` returns assessment versions and their quotes. Overrides are a separate API. Feedback does not change the version.

**What is represented correctly.** Immutable versions, evidence quotes on promise assessments, typed input ids on company assessments, regeneration reason, and overrides kept off the generated row.

**Gaps.**

- Company assessment evidence is an id plus a type, not a foreign key, and the promise-assessment evidence table is not reused for the company narrative.
- `review_status` cannot move. There is no reviewed state in the schema check, and no API.
- Overrides are invisible to the next model version, so a regeneration can repeat a conclusion an analyst already replaced. That is a product gap, not a missing column.
- Promise `status` (`OPEN`, `DELIVERED`, `PARTIAL`, `MISSED`, `EXPIRED`) still sits beside assessment `outcome`. Reconciliation does not set the legacy status. Readers can treat `EXPIRED` or `MISSED` as current when only `lifecycle_status` and the latest assessment were updated.

**Recommendation.** Keep both assessment tables and the override table. Add a foreign key from `trigger_run_id` to `reconciliation_runs` or document it as an opaque id. Surface `review_status` only after a real transition exists. Do not copy override text into the assessment row. When regenerating, pass existing overrides into the model input or record on the new version that overrides were not applied. Keep legacy `promises.status` until a migration maps it to `lifecycle_status` and assessment outcome, and record unmapped values in `legacy_migration_notes`.

**Backfill.** V14 columns are nullable. Rows created before a cause was supplied stay null. No quote backfill is required for assessments that already have `promise_assessment_statements`. Company inputs are written at generation time. Older company assessments with no input rows should stay empty and be described as scope-not-recorded, not as “no evidence existed”.

## What not to remove

Do not drop `promises.statement`, event terms, observation `summary`, development `description`, or assessment narrative in order to be “evidence only”. Those are the current reading of the evidence. The missing piece is a foreign key or join beside them, plus a history row where a link can change.
