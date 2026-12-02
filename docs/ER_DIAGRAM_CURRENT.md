> **Earlier note.** The current system is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). This file is product history or a point-in-time audit. Where it disagrees with the handbook, follow the handbook.

# Current entity relationship diagram

This diagram is the schema created by Flyway V1 through V14. It is not a proposal. A live database was not queried. Cardinalities follow the foreign keys and unique constraints in those migrations.

`evidence` is the legacy table. It is not `statement_references`.

```mermaid
erDiagram
  companies ||--o{ transcripts : "company_id"
  companies ||--o{ company_developments : "company_id"
  companies ||--o{ company_assessments : "company_id"
  companies ||--o{ reconciliation_runs : "company_id"
  users ||--o{ analyst_feedback : "user_id"
  users ||--o{ assessment_overrides : "user_id"

  transcripts ||--o{ promises : "transcript_id"
  transcripts ||--o{ statement_references : "source_document_id"
  transcripts ||--o{ reconciliation_runs : "transcript_id"
  transcripts ||--o{ reconciliation_run_scans : "transcript_id"
  transcripts |o--o{ promise_assessments : "trigger_transcript_id"
  transcripts |o--o{ company_assessments : "trigger_transcript_id"

  promises ||--o{ evidence : "promise_id"
  promises ||--o| promise_embeddings : "promise_id"
  promises ||--o{ promise_events : "promise_id"
  promises ||--o{ progress_observations : "promise_id"
  promises ||--o{ promise_assessments : "promise_id"
  promises ||--o{ promise_developments : "promise_id"
  promises |o--o{ promise_reconciliations : "promise_id"

  statement_references ||--o{ statement_reference_categories : "statement_reference_id"
  statement_references ||--o| promise_reconciliations : "statement_reference_id"
  statement_references ||--o| development_reconciliations : "statement_reference_id"
  statement_references }o--o{ promise_events : "promise_event_statements"
  statement_references }o--o{ progress_observations : "progress_observation_statements"
  statement_references }o--o{ promise_assessments : "promise_assessment_statements"
  statement_references }o--o{ development_updates : "development_update_statements"

  company_developments ||--o{ development_updates : "development_id"
  company_developments ||--o{ promise_developments : "development_id"
  company_developments |o--o{ development_reconciliations : "development_id"

  company_assessments ||--o{ company_assessment_inputs : "company_assessment_id"
  reconciliation_runs ||--o{ reconciliation_run_scans : "run_id"
```

## How to read the cardinalities

- A company has many transcripts, developments, company assessments, and reconciliation runs.
- A transcript has many promises and many statement references. One company and fiscal period is unique.
- A promise has many events, many observations, and many assessments. It has at most one embedding. It does not reference `statement_references` directly.
- Each observation points at one promise. Statements attach through `progress_observation_statements`.
- Each event’s statements attach through `promise_event_statements`. The diagram’s many-to-many is that join.
- A statement has at most one promise reconciliation and at most one development reconciliation.
- A development has many updates. Updates carry statement links. The development row does not.
- `promise_developments` is many-to-many between promises and developments, with `relationship_type`, `explanation`, `confidence`, and `attribution` on the join. Unique on the pair plus the type.
- Company assessment inputs point at other rows by `input_type` and `input_id` without a foreign key. They are drawn as children of the assessment only.
- `analyst_feedback.entity_id` and `assessment_overrides.target_id` have no foreign key, so they are not drawn as links to promises or assessments.
- `promise_reconciliations.run_id`, `development_reconciliations.run_id`, and assessment `trigger_run_id` have no foreign key to `reconciliation_runs`, so those lines are omitted.
- `legacy_migration_notes` has no foreign key and is omitted.

## Delete behavior that the diagram does not show

Transcript delete is restricted by statement references. It cascades reconciliation runs and scans. Promise delete cascades events, observations, assessments, evidence, embeddings, and promise–development links. Statement delete is restricted while any event, observation, assessment, or development update still cites it, and cascades categories and both reconciliation decision tables.
