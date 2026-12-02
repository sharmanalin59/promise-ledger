> **Earlier note.** The current system is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). This file is product history or a point-in-time audit. Where it disagrees with the handbook, follow the handbook.

# Proposed entity relationship diagram

This diagram is a proposal. None of the tables or columns introduced here exist in V1–V14. The current diagram is `ER_DIAGRAM_CURRENT.md`. Existing tables stay, including derived text columns. New pieces are prefixed `proposed_` so they cannot be read as the current catalog.

The proposal only adds evidence links and correction history that the gap analysis found missing. It does not add annual assessments, a workflow engine, or a queue.

```mermaid
erDiagram
  promises |o--o| statement_references : "proposed originating_statement_reference_id"
  company_developments |o--o| statement_references : "proposed originating_statement_reference_id"
  promise_developments ||--o{ proposed_promise_development_revisions : "promise_development_id"
  proposed_promise_development_revisions |o--o| statement_references : "statement_reference_id"
  promise_developments |o--o| statement_references : "proposed supporting_statement_reference_id"
  reconciliation_runs |o--o{ promise_reconciliations : "proposed fk run_id"
  reconciliation_runs |o--o{ development_reconciliations : "proposed fk run_id"
  reconciliation_runs |o--o{ promise_assessments : "proposed fk trigger_run_id"
  reconciliation_runs |o--o{ company_assessments : "proposed fk trigger_run_id"
```

## Additions

| Proposal | Kind | Why |
| --- | --- | --- |
| `promises.originating_statement_reference_id` | Nullable FK to `statement_references`, ON DELETE RESTRICT | The origin is today only the `CREATED` event’s join, plus a copied `source_quote`. |
| `company_developments.originating_statement_reference_id` | Nullable FK, ON DELETE RESTRICT | The development description is free text. Evidence currently starts at the first update. |
| `promise_developments.supporting_statement_reference_id` | Nullable FK, ON DELETE RESTRICT | The impact row has an explanation and no quote. |
| `proposed_promise_development_revisions` | New table | The current unique key blocks a second relationship row and nothing records the previous explanation. |

`proposed_promise_development_revisions` columns: `id` CHAR(36) PK, `promise_development_id` CHAR(36) NOT NULL FK CASCADE, `relationship_type` VARCHAR(20) NOT NULL, `explanation` TEXT NULL, `statement_reference_id` CHAR(36) NULL FK RESTRICT, `created_at` TIMESTAMP(6) NOT NULL. The current `promise_developments` row remains the latest reading. A change inserts a revision. It does not overwrite the previous explanation without a trace.

Foreign keys from `promise_reconciliations.run_id`, `development_reconciliations.run_id`, and both assessment `trigger_run_id` columns to `reconciliation_runs(id)` ON DELETE SET NULL. Those columns already exist. Only the constraint is proposed. SET NULL matches assessment trigger transcripts. CASCADE would delete decision history when a run row disappeared.

## Removals

None in this proposal.

Do not drop `promises.statement`, `promises.source_quote`, `promise_events.previous_terms`, `promise_events.new_terms`, `progress_observations.summary`, `company_developments.description`, `development_updates.summary`, or assessment narrative columns. They are the current reading or a legacy copy. After `originating_statement_reference_id` is backfilled, `source_quote` can stay as a copy.

Do not replace `progress_observations.promise_id` with a many-to-many. One observation remains about one promise. Multiple observations over time stay as many rows.

Do not fold `assessment_overrides` into `promise_assessments` or `company_assessments`. Overrides stay append-only. The application change, not a new table, is to show them beside the generated version and to decide whether regeneration sees them.

## Unchanged evidence links

These already exist and are not redrawn as new: `promise_event_statements`, `progress_observation_statements`, `promise_assessment_statements`, `development_update_statements`, `statement_reference_categories`, and `company_assessment_inputs`.

## Backfill, still proposed

Populate `promises.originating_statement_reference_id` from the `CREATED` event’s statement link. Populate `company_developments.originating_statement_reference_id` from the earliest update that has a statement link. Populate `promise_developments.supporting_statement_reference_id` only when one reconciliation decision identifies both the development and the promise. Leave nulls, and write `legacy_migration_notes`, when the match is missing or ambiguous. Do not parse free text into new statement rows.
