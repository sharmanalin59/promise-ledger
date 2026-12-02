> Detail for the handbook. If this page and the handbook disagree, follow [../PROMISE_LEDGER_HANDBOOK.md](../PROMISE_LEDGER_HANDBOOK.md).

# Companies, transcripts, and extraction

## Trigger

A signed-in user opens a company, submits a transcript, or presses Extract. Extract is `POST /api/transcripts/{id}/extract`. The button is shown only when the displayed status is `NOT_EXTRACTED` (`frontend/src/components/TranscriptQuarter.tsx`).

## Browse path

1. `GET /api/companies` lists the five seeded companies.
2. `GET /api/companies/{id}` returns the company and its transcripts, each with extraction status and the promises stored directly on that transcript.
3. `GET /api/transcripts/{id}` returns one transcript and those promises.
4. `GET /api/promises/{id}` returns the promise, its lifecycle, events, observations, assessments, and source quotes.
5. `GET /api/companies/{id}/developments` and `GET /api/companies/{id}/assessments` return the history added for the company page. The assessments endpoint returns `QUARTERLY` rows only.

`CompanyController`, `TranscriptController`, `PromiseController`, and `CompanyHistoryController` are the entry points. Unknown company or promise is 404.

## Submit path

1. `POST /api/transcripts` with JSON `companyTicker`, `fiscalYear`, `fiscalQuarter`, and `text`.
2. `TranscriptService.submit` rejects an unknown ticker (400), a year outside 2000–2100, or a quarter outside 1–4.
3. The same company, year, and quarter returns 409: `A transcript for {ticker} FY{year} Q{quarter} already exists.` The unique key is `uk_transcripts_company_period`.
4. The row is stored with `ingestion_status=STORED`, `extraction_status=NOT_EXTRACTED`, and a SHA-256 `content_hash`. Content hash is indexed, not unique. Two different quarters may contain the same text.
5. `POST /api/transcripts/pdf` accepts a multipart PDF (max 10 MB) and reads the text before the same validation.

There is no scheduled fetch of filings. A transcript exists only after this call.

## Extract path

`ExtractionController` calls `PromiseExtractionService.extract`. The call is synchronous. The HTTP request stays open until the provider returns and the follow-up stages finish or fail.

1. Reject a missing transcript (404), `PENDING` (409), or `EXTRACTED` / an existing promise for that transcript (409, "Promises have already been extracted").
2. Reject an unconfigured provider (503). Gemini is the default, so a missing `GEMINI_API_KEY` does this unless Secrets Manager supplies it.
3. Set status `PENDING` in its own transaction.
4. `SelectingLlmClient.completeExtraction` sends the system prompt `prompts/promise-extraction.txt` and the transcript wrapped in `<transcript>` tags. The client is Claude, Gemini, Ollama, or Grok. Only Gemini attaches the extraction JSON schema on this call. Reconciliation and assessment use `complete` and do not send that schema.
5. Parse JSON. `promises` and `statements` are required lists. They may be empty. A quote must occur in the transcript after whitespace and a few punctuation characters are normalized. A quote may skip a repeated PDF running header (`Page N of M` and the banner lines that precede it at least three times) and may not skip spoken words. The reporting period is copied from the transcript, not from the model. The server still validates every provider. One invalid item rejects the whole response.
6. In one transaction, save promises, statement references, and categories, then set `EXTRACTED`. A second save for the same transcript is 409.
7. After that transaction commits, four stages run. Each has its own try/catch. A failure there does **not** roll back the extracted rows and does **not** change the HTTP status to an error:

   - `ReconciliationService.reconcile` for `PROMISE_NEW`, `PROMISE_REAFFIRMED`, `PROMISE_REVISED`, `PROMISE_PROGRESS`
   - `DevelopmentReconciliationService.reconcile` for `DEVELOPMENT` and `DEVELOPMENT_UPDATE`
   - `PromiseAssessmentService.assessTranscriptQuarter`
   - `CompanyAssessmentService.assessTranscriptQuarter`

8. On a provider timeout the status is 504 and the transcript is `FAILED`. On other provider or validation failures the status is 502 and the transcript is `FAILED`. A database error while saving is 500 and `FAILED`. The 409 conflict path does not mark the row failed. `FAILED` can be extracted again. `EXTRACTED` cannot.

Statement identity is the transcript plus the SHA-256 of the stripped quote plus the source location (`uk_statement_references_identity` in V8). Categories live in `statement_reference_categories`. Attribution is `REPORTED` or `INFERRED`. An inferred statement keeps the quote and puts the reading in `interpretation`.

## Tables written

`transcripts`, `promises`, `statement_references`, `statement_reference_categories`. The later stages write the reconciliation and assessment tables. See [reconciliation-and-assessments.md](reconciliation-and-assessments.md).

## Logging

SLF4J through Logback. Lines are key=value, not JSON. A successful extract can be followed by `transcriptId` and `runId` through `stage=started`, `provider-response`, `validation`, and `completed`. Fields include `provider`, `model`, `durationMs`, `responseChars`, and the candidate/saved counts. The completed line always logs `rejectedCount=0` because a rejected model reply never reaches that line. Validation rejection is `stage=validation status=rejected` at WARN, with the reason, and the error list at DEBUG.

Provider failures log ERROR and pass the exception, so the stack trace is present. Timeout is WARN. Later-stage failures log ERROR with `reason=` set to the exception message and do **not** pass the throwable, so those lines have no stack trace. SCRUM-40 asked for stack traces on failures and for token counts. Token counts are not logged. There is no retry log line because nothing retries.

The transcript body, the prompt, the model body, API keys, and the session cookie are not written. `responseChars` is a length, not the text.

## Resilience

Each provider uses a JDK HTTP client read timeout, default `120s` (`CLAUDE_TIMEOUT`, `GEMINI_TIMEOUT`, `OLLAMA_TIMEOUT`, `XAI_TIMEOUT`). Claude retries transient failures, opens its own circuit after repeated failures, and limits how many calls run at once. Those controls are in `ClaudeClient`. They do not apply to Gemini, Ollama, or Grok. Resilience4j is not a dependency. A Claude extract records token use on `extraction_runs` when the provider returns it.

## Success and failure

| Situation | HTTP | Transcript status | Rows |
| --- | --- | --- | --- |
| Valid reply | 200 | `EXTRACTED` | Promises and statements from that reply. Follow-up rows only if that stage accepts the model output |
| Same quarter again | 409 | unchanged | none |
| Extract again after success | 409 | `EXTRACTED` | none |
| Provider down or bad JSON | 502 | `FAILED` | no promises from that attempt |
| Provider too slow | 504 | `FAILED` | no promises from that attempt |
| Key missing | 503 | unchanged (`NOT_EXTRACTED` if extract never started) | none |
| Follow-up stage rejects the classifier | 200 | `EXTRACTED` | statements remain. That stage writes nothing for the rejected item |

## Verify

Submit two different quarters, extract each, then submit the first quarter again and extract the first transcript again. Expect two 409 responses and no extra promise rows. `TranscriptApiTests`, `PromiseExtractionApiTests`, and `LedgerWorkflowTests` cover this. Only `LedgerWorkflowTests` was executed for this guide (2026-11-25, 2 tests, 0 failures).

## Not implemented

Async extraction, a job table, retries, and token-usage metrics. The compose file still notes that SQS is not turned on.
