> **Earlier note.** The current system is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). This file is product history or a point-in-time audit. Where it disagrees with the handbook, follow the handbook.

# Reconciliation and observability audit

Source: `ReconciliationRunService`, `ReconciliationService`, `DevelopmentReconciliationService`, `HybridCandidateRetriever`, `PromiseAssessmentService`, `CompanyAssessmentService`, and V9, V10, and V14. No live log file or database was inspected. Logging configuration sends these lines to stdout. There is no log file path in `application.properties`.

## What a run does

Extraction calls `executeAfterExtraction` after statements are saved. `POST /api/transcripts/{id}/reconcile` calls `retry`, which requires `extractionStatus` `EXTRACTED` and loads statements with `findBySourceDocument_Id`. Both call `execute`.

`execute` inserts a `reconciliation_runs` row in `RUNNING`, then:

1. Records a `BACKWARD` scan for the source transcript.
2. Reconciles that transcript’s statements against existing promises, then against existing developments.
3. Loads later statement references for the same company with `findLaterPeriods` (`fiscal_year` greater, or the same year and a later quarter).
4. For each later statement, deletes a promise or development reconciliation row only when its outcome is `UNRELATED` or `REVIEW_REQUIRED`, then records one `FORWARD` scan per distinct later transcript.
5. Reconciles those later statements again.
6. Counts rows whose `run_id` is this run.
7. Assesses the source quarter and any other quarter that received a linking decision in this run.
8. Sets `COMPLETED`, or `FAILED` when the failure count is greater than zero.

An exception outside a single statement marks the run `FAILED`, stores a trimmed `error_detail`, sets `failure_count` to 1, and zeroes the other counters. The method returns the run. It does not fail the extract HTTP call. A classifier failure inside one statement is counted and logged with the exception. That statement’s decision is not saved, so a later retry can try it again.

There is no `@Scheduled` method and no queue. Nothing starts a run except extraction and the retry endpoint.

## Direction

**Backward.** The new transcript’s statements are compared with promises and developments that already exist. `HybridCandidateRetriever` selects promises for the same company whose statement, category, project, segment, metric, target, or timeframe matches a term, limited by the embedding limit. The SQL has no predicate on `lifecycle_status` or legacy `status`. A `WITHDRAWN`, `CLOSED`, or `EXPIRED` promise is still a candidate when the words match. Development candidates are the same company’s developments whose `description` matches, `ORDER BY updated_at DESC LIMIT 8`, with no status filter. So resolved and withdrawn developments are eligible.

That is company-wide historical matching by shared terms. It is not a separate expired-promise index, and it does not exclude closed records.

**Forward.** Later statements that were already extracted are reconciled again. The service does not re-extract later transcripts. A later transcript that has not been extracted has no statement references and is not scanned. `releaseUnlinked` does not delete `NEW_PROMISE`, `REVISED_PROMISE`, `PROGRESS_UPDATE`, `SAME_PROMISE_OR_REAFFIRMATION`, `WITHDRAWAL_OR_CLOSURE`, `CONTRADICTION`, `NEW_DEVELOPMENT`, `UPDATE`, or `RESOLUTION`. Those decisions stick. Only non-linking outcomes are cleared so the forward pass can link them.

Linking promise outcomes must name a promise id from the retrieved candidates. A second reconcile of a statement that still has a decision row is skipped. That is what keeps a retry from inserting a second event, observation, development update, or link for the same statement.

## Multiple observations

Each accepted `PROGRESS_UPDATE` inserts one `progress_observations` row for one promise and links the statement. Another statement in a later quarter can insert another observation for the same promise. The unique key that prevents duplicates is the one reconciliation row per statement, not a unique key on the observation. Two different quotes can both be observations of one promise. One observation is not shared by two promises.

## Development impacts

A development decision may name a same-company promise id. The service can insert `promise_developments` with type `AFFECTS`, `ENABLES`, `BLOCKS`, or `CONTRADICTS`. `UPDATE` does not set the development to `RESOLVED`. `RESOLUTION` is the outcome that closes it, and only when the quote says the issue is over. The impact row has explanation, confidence, and attribution. It has no statement foreign key and no revision table. See `STATEMENT_REFERENCE_GAP_ANALYSIS.md`.

## Assessment regeneration

After the passes, the affected set is the source quarter plus the fiscal period of each linking decision in this run. `UNRELATED` and `REVIEW_REQUIRED` do not add a period. The service then calls `assessQuarter` for promises and for the company on each selected period. It does not assess every later quarter merely because an earlier quarter was regenerated.

Both assessment services write a new version when the `run_key` changes. They do not update the previous row’s summary. `regeneration_reason`, `trigger_transcript_id`, `trigger_run_id`, and `superseded_version` are set when an `AssessmentCause` is present. Direct calls that do not set a cause leave those columns null. The first version’s reason is `Generated from FY{year} Q{quarter} transcript.` A later version’s reason is `Regenerated because a newly uploaded FY{year} Q{quarter} transcript revealed evidence relevant to this assessment.`

Promise assessments with only a `CREATED` event and no progress evidence short-circuit to `INSUFFICIENT_EVIDENCE` and `UNDETERMINED` without a model call. Company assessments with nothing to say use the fixed sentence `There is not enough evidence to assess this company for the quarter.`

Analyst overrides are not an input to this regeneration.

## Persistent run metadata

| Asked for | Present |
| --- | --- |
| Persistent run id | `reconciliation_runs.id` |
| Correlation id | The run id is the correlation id. Logs also include `transcriptId`, `companyId`, `extractionRunId` |
| Initiator | Not stored. No user id |
| Manual or scheduled | `trigger_reason` is `TRANSCRIPT_EXTRACTED` or `RETRY`. There is no scheduled value |
| Status | `RUNNING`, `COMPLETED`, `FAILED` |
| Timestamps | `started_at`, `finished_at` |
| Scanned sources | `reconciliation_run_scans` with direction, transcript id, and period. Not each statement id |
| Match counts | `statements_considered`, `candidates_retrieved`, `accepted_count`, `unrelated_count`, `uncertain_count`, `created_count`, `skipped_count`, `failure_count` |
| Affected records | Decision rows with this `run_id`, plus assessments whose `trigger_run_id` was set. `run_id` is not a foreign key |
| Errors | `error_detail` on a failed run. Per-statement failures increment `failure_count` and are logged with the exception. They are not separate rows |
| Retry metadata | A new run with `trigger_reason` `RETRY` and `extraction_run_id` null |

`GET /api/transcripts/{id}/reconciliation-runs` and `GET /api/reconciliation-runs/{id}` return the stored run, scans, and decisions. They do not start work.

## Refresh does not reuse a run

The ticket asks to verify that refresh retrieves an existing run and does not start another run.

The read endpoints do that. The UI control named refresh does not. Company and transcript pages reload `GET` company, promise, and transcript routes. They do not call the run endpoints.

The control labelled `Retry reconciliation` calls `POST /api/transcripts/{id}/reconcile`. That handler always inserts a new run when the transcript is extracted. It never returns the previous run as the result of the POST. Idempotence applies to promise events, observations, development updates, and links, because an existing linking decision is skipped. It does not apply to the run row. Repeated retries add run rows and can still reassess a quarter when the run key changes.

There is no API whose contract is “return the latest run or start one if absent”.

## Logs

`ReconciliationRunService` logs at INFO: transcript id, company id, period, extraction run id, reconciliation run id, stage, direction, counts, duration, and terminal status. Per-candidate detail is DEBUG in the reconciliation services. The messages use identifiers and reason codes. The statements inspected for this audit do not log transcript text, prompts, or credentials. A failed item log includes the exception.

Production level is INFO. The `local` profile sets DEBUG for `com.promiseledger.extraction` and `com.promiseledger.transcript`. This audit did not tail a running process, so it does not claim those lines were emitted in an environment.
