> Detail for the handbook. If this page and the handbook disagree, follow [../PROMISE_LEDGER_HANDBOOK.md](../PROMISE_LEDGER_HANDBOOK.md).

# Reconciliation and quarterly assessments

These stages run at the end of a successful extract, after the statement rows are committed. They also run when a test calls the service directly. Nothing schedules them for a missing quarter.

Domain rules that the code enforces are written in [docs/08_DOMAIN_SCHEMA.md](../../08_DOMAIN_SCHEMA.md). This page is the call path.

## Promise reconciliation

**Trigger.** A saved statement whose categories include `PROMISE_NEW`, `PROMISE_REAFFIRMED`, `PROMISE_REVISED`, or `PROMISE_PROGRESS`.

**Path.**

1. `ReconciliationService.reconcile` opens a transaction per statement.
2. A row already in `promise_reconciliations` for that statement is skipped. The unique key is `statement_reference_id`.
3. `HybridCandidateRetriever` searches the same company. Structured search keeps tokens of length 4 or more, or any token with a digit, drops a short stop-word list, and uses at most 8 terms in an `ILIKE` against the promise statement and its category, project, segment, metric, target, and timeframe. A changed date does not remove a candidate.
4. If `embeddings.enabled` is true and the Gemini embedding client is configured, `PromiseEmbeddingStore` refreshes `promise_embeddings` (`vector(768)`, HNSW cosine index from V9) and the retriever merges semantic neighbours. Distance is a rank. It is not stored as a probability and it is not the decision.
5. If embeddings are disabled or the embedding call fails, retrieval mode is `STRUCTURED` and the statement is still classified.
6. The classifier prompt is `prompts/promise-reconciliation.txt`. The model must return the statement id it was given and, for a linked outcome, a promise id from the candidate list.
7. `NEW_PROMISE` inserts a promise whose statement and source quote are the exact quote, plus a `CREATED` event. `SAME_PROMISE_OR_REAFFIRMATION` adds a `REAFFIRMED` event. `REVISED_PROMISE` updates `promises.statement` and stores the previous wording on a `REVISED` event. `PROGRESS_UPDATE` adds a `progress_observations` row whose summary is the exact quote. `WITHDRAWAL_OR_CLOSURE` sets lifecycle `WITHDRAWN`. `CONTRADICTION`, `UNRELATED`, and `REVIEW_REQUIRED` do not change the promise. `UNCERTAIN` is stored as `REVIEW_REQUIRED`.

The model's `promises` array on the extraction reply can also insert a promise before this stage. An end-to-end run that wants one promise per quote returns an empty `promises` array and lets `NEW_PROMISE` create it. Otherwise the same quote can become two promise rows.

**Failure.** Invalid classifier JSON throws inside the statement transaction, which rolls back that decision. The statement reference stays. The extract HTTP call still returns 200. The log line has `stage=reconciliation status=failed` and no stack trace.

## Development reconciliation

**Trigger.** Category `DEVELOPMENT` or `DEVELOPMENT_UPDATE`.

**Path.** `DevelopmentReconciliationService` uses the same one-statement transaction and unique `development_reconciliations.statement_reference_id`. Candidates are same-company developments whose description matches the quote's terms (`ILIKE`, limit 8). Outcomes:

| Outcome | Effect |
| --- | --- |
| `NEW_DEVELOPMENT` | Inserts `company_developments` with the quote as the description, plus one `development_updates` row |
| `UPDATE` | Appends an update on a supplied candidate. Does not set `RESOLVED` |
| `RESOLUTION` | Sets `RESOLVED` and keeps earlier updates. Only when the quote says the issue is over |
| `UNRELATED`, `REVIEW_REQUIRED` | Decision row only |

Impact direction and areas are stored only when attribution is `REPORTED`. An optional promise link (`AFFECTS`, `ENABLES`, `BLOCKS`, `CONTRADICTS`) is stored only for a promise id the retriever supplied. Silence in a later quarter does not resolve a development.

## Promise assessment

**Trigger.** `assessTranscriptQuarter` for the transcript's company and calendar quarter.

**Path.** `PromiseAssessmentService` loads events, observations, evidence, and earlier assessments. Lifecycle on the assessment is copied from the promise (`ACTIVE`, `WITHDRAWN`, `CLOSED`), not from the model. The promise row's own lifecycle is `OPEN`, `REAFFIRMED`, `REVISED`, `WITHDRAWN`, or `CLOSED`.

If there is no observation, no evidence, and no event other than `CREATED`, the service does not call the model. It stores progress `INSUFFICIENT_EVIDENCE`, outcome `UNDETERMINED`, explanation "No progress evidence is recorded for this quarter.", and uncertainty "A missing update is not treated as a miss."

Otherwise the prompt is `prompts/promise-assessment.txt`. Progress other than insufficient evidence must cite a statement that is on an observation or on a non-`CREATED` event. A quote that exists only on the `CREATED` event is not evidence. The explanation must not be a copy of a supplied quote. The same `run_key` returns the existing row. A new observation or event produces `version + 1`. Prior rows stay. `MISSED` is stored only when the accepted classifier output says so and cites a statement. The pipeline does not invent `MISSED` from a missing quarter.

## Company assessment

**Trigger.** The same quarter, after promise assessment.

**Path.** `CompanyAssessmentService` loads developments, promise history, promise assessments, and source statements in `FINANCIAL_FACT`, `RISK`, `OPPORTUNITY`, `OUTLOOK`, `DEVELOPMENT`, and `DEVELOPMENT_UPDATE`. If none of those are material, it stores the summary "There is not enough evidence to assess this company for the quarter." and does not call the model. A brand-new promise with only an insufficient-evidence assessment is not material.

Otherwise `prompts/company-assessment.txt` is used. The summary must not equal a quote, a development description, an update, a promise statement, or the previous quarterly summary. Digit sequences in the written fields must already appear in that corpus. Buy/sell/hold style recommendations are rejected unless those words are already in the corpus. The same run key skips. Changed inputs insert a new version and rows in `company_assessment_inputs`. Only `QUARTERLY` is written. `inferred_meaning` is its own column. Risks and opportunities are separate columns, not one `risks_and_opportunities` field. SCRUM-47 named that combined field. The implementation split it.

A rejected company-assessment reply logs `Classifier output was rejected` and leaves the previous version in place. The extract call still returns 200.

## Verify

`ReconciliationTests`, `DevelopmentReconciliationTests`, `PromiseAssessmentTests`, `CompanyAssessmentTests`, and `LedgerWorkflowTests` drive these stages with a stubbed `ClaudeClient` and `llm.provider=claude`. Embeddings are off in the default test properties, except reconciliation tests that turn them on and stub `EmbeddingClient`. Only `LedgerWorkflowTests` was executed while preparing this guide.

## Not implemented

Half-year, nine-month, annual, and long-term generation. Automatic resolution of a development when a quarter is missing. Using analyst text as model input.
