> **Earlier note.** The current system is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). This file is product history or a point-in-time audit. Where it disagrees with the handbook, follow the handbook.

# Backend API inventory

Source: Spring controllers under `backend/src/main/java` as of Flyway V1–V14. This inventory was read from those classes, their request and response records, and the services they call. It was not taken from Jira. Example JSON shows the field shape of those records. It is not a captured live response.

The running process was not called. A process started before these routes existed answers unknown paths with `No static resource …`.

There is no `server.servlet.context-path`. Spring Boot’s default port is 8080 because `server.port` is not set. There is no pagination and no client sort parameter on any endpoint. Lists are the full result for the five seeded companies.

## Conventions

Authentication is a username and password session. `SecurityConfig` permits `POST /api/auth/login`, `GET /api/auth/csrf`, and `/error`. Every other request requires an authenticated session. The session cookie is `JSESSIONID` (HttpOnly, SameSite Lax, timeout `SESSION_TIMEOUT` default 30 minutes).

State-changing requests also need the CSRF cookie `XSRF-TOKEN` and header `X-XSRF-TOKEN`. The SPA loads the token from `GET /api/auth/csrf` and sends that token value. A missing or bad CSRF token is 403 `Access is denied.` A missing session is 401 `Authentication is required.`

Bean validation failures are 400 with `detail` `One or more fields are invalid.` and an `errors` array of `{ "field", "message" }`. A body that is not the expected JSON is 400 `Request body is missing or is not valid JSON with the expected field types.`

`ProblemDetail` responses use `type`, `title`, `status`, `detail`, and `instance`.

No endpoint is an empty placeholder. Domains with no controller are listed as missing.

## Authentication and users

There is no user-administration API. The demo user is created at startup by `DemoUserInitializer` when `app.demo-user.enabled` is true and the username is absent. Defaults in main `application.properties` are enabled, username `demo`, password `demo`. Those values are configuration, not an API.

### GET `/api/auth/csrf`

| | |
| --- | --- |
| Handler | `AuthController.csrf` |
| Purpose | Issue the CSRF token the browser must send on later POST and PUT calls. |
| Request | None. |
| Response | `AuthController.CsrfResponse` |
| Auth | Public. |
| Status | Implemented. |
| Services | None. Spring Security supplies `CsrfToken`. |

```json
{ "token": "<csrf-token>", "headerName": "X-XSRF-TOKEN" }
```

The response also sets the `XSRF-TOKEN` cookie.

### POST `/api/auth/login`

| | |
| --- | --- |
| Handler | `AuthController.login` |
| Purpose | Authenticate and store the session. |
| Request | `LoginRequest`: `username` (`@NotBlank`), `password` (`@NotBlank`). Username is trimmed and lower-cased. |
| Response | `AuthUserResponse`, 200. |
| Auth | Public. Still requires a CSRF token. |
| Status | Implemented. |
| Services | `AuthenticationManager`, `SecurityContextRepository.saveContext`. `DatabaseUserDetailsService` loads the user. |

```json
{ "username": "demo", "password": "<password>" }
```

```json
{ "username": "demo" }
```

Errors: 400 when a field is blank. 401 `Invalid username or password.`

### GET `/api/auth/me`

| | |
| --- | --- |
| Handler | `AuthController.me` |
| Purpose | Return the signed-in username. |
| Response | `AuthUserResponse`. |
| Auth | Session required. |
| Status | Implemented. |
| Services | None. Reads `@AuthenticationPrincipal UserDetails`. |

```json
{ "username": "demo" }
```

Errors: 401 `Authentication is required.`

### POST `/api/auth/logout`

| | |
| --- | --- |
| Handler | Not a controller. `SecurityConfig` logout on `/api/auth/logout`. |
| Purpose | Invalidate the session and delete `JSESSIONID` and `XSRF-TOKEN`. |
| Request | No body. |
| Response | 204, empty body (`HttpStatusReturningLogoutSuccessHandler`). |
| Auth | Session and CSRF required. |
| Status | Implemented. |
| Services | Spring Security logout. |

## Companies

Companies are the five rows inserted by `V2__seed_companies.sql`: KPITTECH, COFORGE, NEWGEN, PERSISTENT, LTIM. There is no create, update, or delete company endpoint and no coverage or configuration endpoint.

### GET `/api/companies`

| | |
| --- | --- |
| Handler | `CompanyController.list` |
| Purpose | List companies for the selector. |
| Response | `List<CompanyResponse>`, sorted by name, case-insensitive. |
| Auth | Session. |
| Pagination | None. |
| Status | Implemented. |
| Services | `CompanyQueryService.listCompanies` → `CompanyRepository.findAll`. |

```json
[{ "id": "00000000-0000-0000-0000-000000000001", "name": "Coforge", "ticker": "COFORGE" }]
```

### GET `/api/companies/{companyId}`

| | |
| --- | --- |
| Handler | `CompanyController.company` |
| Purpose | Company ledger: each stored transcript quarter and the promises created from that transcript. This is not the company-wide promise history. Promises restated in a later quarter stay on their original transcript. |
| Path | `companyId` UUID. |
| Response | `CompanyLedgerResponse`. |
| Auth | Session. |
| Status | Implemented. |
| Services | `CompanyQueryService.getLedger` → `CompanyRepository.findById`, `TranscriptRepository.findByCompanyIdOrderByFiscalYearDescFiscalQuarterDesc`, `PromiseRepository.findByTranscriptIdOrderByCreatedAtAsc`. |

```json
{
  "id": "00000000-0000-0000-0000-000000000001",
  "name": "Coforge",
  "ticker": "COFORGE",
  "quarters": [
    {
      "fiscalYear": 2026,
      "fiscalQuarter": 1,
      "transcriptId": "00000000-0000-0000-0000-000000000010",
      "extractionStatus": "EXTRACTED",
      "extractionError": null,
      "promises": [
        {
          "id": "00000000-0000-0000-0000-000000000020",
          "statement": "We plan to hire 500 engineers by March 2027.",
          "category": "HIRING",
          "importance": "HIGH",
          "timeframe": "by March 2027",
          "status": "OPEN",
          "assessment": "Open"
        }
      ]
    }
  ]
}
```

`extractionStatus` is `NOT_EXTRACTED`, `PENDING`, `EXTRACTED`, or `FAILED`. `importance` is `HIGH`, `MEDIUM`, or `LOW`. `status` is the legacy promise status `OPEN`, `DELIVERED`, `PARTIAL`, `MISSED`, or `EXPIRED`. `assessment` is a display label from `PromiseAssessment.labelFor`, not a quarterly assessment row.

Errors: 400 if `companyId` is not a UUID. 404 `Company {id} was not found.`

### GET `/api/companies/{companyId}/promises`

| | |
| --- | --- |
| Handler | `CompanyHistoryController.promises` |
| Purpose | Every promise for the company, regardless of quarter. |
| Response | `List<CompanyWorkspaceService.PromiseRow>`, sorted by statement. |
| Auth | Session. |
| Status | Implemented. |
| Services | `CompanyWorkspaceService.promises` → `PromiseRepository` by company, after `CompanyRepository.existsById`. |

```json
[
  {
    "id": "00000000-0000-0000-0000-000000000020",
    "statement": "We plan to hire 500 engineers by March 2027.",
    "category": "HIRING",
    "lifecycleStatus": "OPEN",
    "status": "OPEN",
    "transcriptId": "00000000-0000-0000-0000-000000000010",
    "fiscalYear": 2026,
    "fiscalQuarter": 1
  }
]
```

`lifecycleStatus` is `OPEN`, `REAFFIRMED`, `REVISED`, `WITHDRAWN`, or `CLOSED`.

Errors: 404 `Company {id} was not found.`

## Company coverage and configuration

Missing. Nothing in the controllers configures coverage, fiscal calendars, watchlists, or which quarters a company should have. A quarter exists in the API only after a transcript is stored. The quarter route can still be called for a company with no transcript and returns a workspace whose `transcriptId` is null.

## Transcript ingestion and uploads

### POST `/api/transcripts`

| | |
| --- | --- |
| Handler | `TranscriptController.submit` |
| Purpose | Store plain-text transcript for one company quarter. |
| Request | `SubmitTranscriptRequest`. |
| Response | `TranscriptResponse`, 201. |
| Auth | Session and CSRF. |
| Status | Implemented. |
| Services | `TranscriptService.submit` → `CompanyRepository.findByTicker`, `TranscriptRepository.existsByCompanyAndFiscalYearAndFiscalQuarter`, `TranscriptRepository.saveAndFlush`. |

| Field | Rules |
| --- | --- |
| `companyTicker` | Required, trimmed, upper-cased. Must match a seeded ticker. |
| `fiscalYear` | Required integer, 2000–2100. |
| `fiscalQuarter` | Required integer, 1–4. |
| `text` | Required, not blank, at most 500000 characters. |

```json
{
  "companyTicker": "COFORGE",
  "fiscalYear": 2026,
  "fiscalQuarter": 1,
  "text": "We plan to hire 500 engineers by March 2027."
}
```

```json
{
  "id": "00000000-0000-0000-0000-000000000010",
  "companyTicker": "COFORGE",
  "companyName": "Coforge",
  "fiscalYear": 2026,
  "fiscalQuarter": 1,
  "textLength": 48,
  "createdAt": "2026-11-26T00:00:00Z"
}
```

Errors: 400 with `errors` for bean validation. 400 `Unknown companyTicker '…'. Supported tickers: …`. 409 `A transcript for {ticker} FY{year} Q{quarter} already exists.`

### POST `/api/transcripts/pdf`

| | |
| --- | --- |
| Handler | `TranscriptController.uploadPdf` |
| Purpose | Extract text from a PDF, then store it through the same path as plain text. |
| Request | `multipart/form-data`: `companyTicker`, `fiscalYear`, `fiscalQuarter`, `file`. |
| Response | `TranscriptResponse`, 201. |
| Auth | Session and CSRF. |
| Status | Implemented. |
| Services | `PdfTextExtractor.extract`, then `TranscriptService.submit`. |

PDF rules, all 400: file required (`A PDF file is required.`); name must end in `.pdf` (`File must be a PDF.`); at most 10 MB (`PDF must be at most 10 MB.`); unreadable (`The PDF could not be read.`); no text (`The PDF contains no extractable text.`). After extraction, the same ticker, year, quarter, and length rules as plain text apply. Those failures are a single 400 detail string, not the `errors` array, because the service validates the built request itself.

Multipart limits in `application.properties` are 10 MB file and 11 MB request.

## Transcript retrieval

### GET `/api/transcripts/{id}`

| | |
| --- | --- |
| Handler | `TranscriptController.get` |
| Purpose | Return the stored text, extraction status, and promises created from this transcript. |
| Path | `id` UUID. |
| Response | `TranscriptDetailResponse`. Promises ordered by `createdAt`. |
| Auth | Session. |
| Status | Implemented. |
| Services | `TranscriptService.get` → `TranscriptRepository.findById`, `PromiseRepository.findByTranscriptIdOrderByCreatedAtAsc`. |

```json
{
  "id": "00000000-0000-0000-0000-000000000010",
  "companyId": "00000000-0000-0000-0000-000000000001",
  "companyTicker": "COFORGE",
  "companyName": "Coforge",
  "fiscalYear": 2026,
  "fiscalQuarter": 1,
  "text": "We plan to hire 500 engineers by March 2027.",
  "createdAt": "2026-11-26T00:00:00Z",
  "extractionStatus": "NOT_EXTRACTED",
  "extractionError": null,
  "promises": []
}
```

Promise items use the same fields as the ledger promise summary. Errors: 404 `Transcript {id} was not found.`

There is no list-all-transcripts endpoint and no delete or replace endpoint.

### POST `/api/transcripts/{transcriptId}/extract`

| | |
| --- | --- |
| Handler | `ExtractionController.extract` |
| Purpose | Extract statement references synchronously, save them, then run bidirectional reconciliation and affected-quarter assessments. |
| Path | `transcriptId` UUID. No body. |
| Response | `ExtractionResponse`, 200. |
| Auth | Session and CSRF. |
| Status | Implemented. Not a queue. |
| Services | `PromiseExtractionService.extract`. After the extraction transaction commits it calls `ReconciliationRunService.executeAfterExtraction`. |

```json
{
  "transcriptId": "00000000-0000-0000-0000-000000000010",
  "promiseCount": 1,
  "promises": [
    {
      "id": "00000000-0000-0000-0000-000000000020",
      "statement": "We plan to hire 500 engineers by March 2027.",
      "sourceQuote": "We plan to hire 500 engineers by March 2027.",
      "category": "HIRING",
      "importance": "HIGH",
      "timeframe": "by March 2027",
      "status": "OPEN"
    }
  ],
  "statementCount": 1,
  "statements": [
    {
      "id": "00000000-0000-0000-0000-000000000030",
      "exactQuote": "We plan to hire 500 engineers by March 2027.",
      "speaker": null,
      "speakerRole": null,
      "sourceLocation": null,
      "categories": ["PROMISE_NEW"],
      "attribution": "REPORTED",
      "interpretation": null,
      "confidence": null,
      "fiscalYear": 2026,
      "fiscalQuarter": 1,
      "extractionRunId": "00000000-0000-0000-0000-000000000040"
    }
  ]
}
```

`promiseCount` can be 0 when statements were saved but none became new promises. The reconciliation run id is not in this body. Per-statement classifier failures stay inside the run and do not change this HTTP status.

Errors:

| Status | When |
| --- | --- |
| 404 | Transcript was not found. |
| 409 | Already extracted, or promises already exist for the transcript, or status is `PENDING`. |
| 503 | The selected LLM client is not configured. |
| 504 | The model call timed out. Nothing was saved. |
| 502 | The model response was unusable. Nothing was saved. |
| 500 | Persistence failed after a model response. |

## Statement references

Missing as a resource. There is no list, get, or search endpoint. Statement references are created only by extraction. They are returned inside `ExtractionResponse.statements` and later as quote objects on promise events, observations, assessments, and development updates.

Quote object shape (`PromiseDetailResponse.QuoteItem` and `CompanyHistoryService.QuoteView`):

```json
{
  "statementReferenceId": "00000000-0000-0000-0000-000000000030",
  "exactQuote": "We plan to hire 500 engineers by March 2027.",
  "transcriptId": "00000000-0000-0000-0000-000000000010",
  "fiscalYear": 2026,
  "fiscalQuarter": 1,
  "speaker": null,
  "speakerRole": null,
  "sourceLocation": null
}
```

## Promises

### GET `/api/promises/{promiseId}`

| | |
| --- | --- |
| Handler | `PromiseController.get` |
| Purpose | Promise timeline: current wording, legacy evidence rows, events, observations, and quarterly assessments. |
| Response | `PromiseDetailResponse`. |
| Auth | Session. |
| Status | Implemented. `speaker` on the promise itself is always null. Speaker, when present, is on each quote. |
| Services | `PromiseQueryService.getPromise` → promise, evidence, events, observations, and assessments repositories. |

```json
{
  "id": "00000000-0000-0000-0000-000000000020",
  "statement": "We plan to hire 500 engineers by March 2027.",
  "sourceQuote": "We plan to hire 500 engineers by March 2027.",
  "category": "HIRING",
  "importance": "HIGH",
  "timeframe": "by March 2027",
  "status": "OPEN",
  "assessment": "Open",
  "lifecycleStatus": "OPEN",
  "speaker": null,
  "company": { "id": "00000000-0000-0000-0000-000000000001", "name": "Coforge", "ticker": "COFORGE" },
  "transcript": { "id": "00000000-0000-0000-0000-000000000010", "fiscalYear": 2026, "fiscalQuarter": 1 },
  "evidence": [],
  "events": [
    {
      "id": "00000000-0000-0000-0000-000000000050",
      "eventType": "CREATED",
      "previousTerms": null,
      "newTerms": "We plan to hire 500 engineers by March 2027.",
      "reason": null,
      "occurredAt": "2026-11-26T00:00:00Z",
      "quotes": []
    }
  ],
  "observations": [],
  "assessments": []
}
```

`evidence` is the legacy `evidence` table (`sourceType` `FINANCIAL_STATEMENT`, `EXCHANGE_FILING`, `INVESTOR_PRESENTATION`, or `EARNINGS_CALL`). It is not the statement-reference graph. There is no API that writes evidence.

Assessment items add `periodStart`, `periodEnd`, `version`, `progress` (`ON_TRACK`, `AT_RISK`, `BEHIND`, `INSUFFICIENT_EVIDENCE`), `outcome` (`ACHIEVED`, `PARTIALLY_ACHIEVED`, `MISSED`, `UNDETERMINED`), `lifecycleStatus` (`ACTIVE`, `WITHDRAWN`, `CLOSED`), `explanation`, `interpretation`, `attribution`, `uncertainty`, `insufficientEvidence`, `quotes`, `generatedAt`, `regenerationReason`, and `supersededVersion`.

Errors: 404 `Promise {id} was not found.`

There is no promise write API. Promises are created and revised only by reconciliation.

## Promise events and progress observations

Missing as their own resources. Both are nested in `GET /api/promises/{promiseId}` and, for the quarter of their supporting statements, in the quarter workspace below. There is no endpoint that posts an event or an observation.

Quarter event and observation rows:

```json
{
  "id": "00000000-0000-0000-0000-000000000050",
  "eventType": "CREATED",
  "promiseId": "00000000-0000-0000-0000-000000000020",
  "promiseStatement": "We plan to hire 500 engineers by March 2027.",
  "newTerms": "We plan to hire 500 engineers by March 2027.",
  "occurredAt": "2026-11-26T00:00:00Z"
}
```

```json
{
  "id": "00000000-0000-0000-0000-000000000060",
  "promiseId": "00000000-0000-0000-0000-000000000020",
  "promiseStatement": "We plan to hire 500 engineers by March 2027.",
  "summary": "500 engineers remain unfinished.",
  "observedAt": "2026-11-26T00:00:00Z"
}
```

The quarter query includes events of type `CREATED`, `REAFFIRMED`, and `REVISED` whose linked statements fall in that fiscal period. `WITHDRAWN` and `CLOSED` events are on the promise timeline and are not in this quarter list. Observations are included when a linked statement is in the period. Membership uses the statement’s fiscal year and quarter, not `occurredAt` or `observedAt`.

## Company developments

### GET `/api/companies/{companyId}/developments`

| | |
| --- | --- |
| Handler | `CompanyHistoryController.developments` |
| Purpose | All developments for the company, with updates, supporting quotes, and promise links. |
| Response | `List<CompanyHistoryService.DevelopmentView>`. |
| Auth | Session. |
| Status | Implemented. |
| Services | `CompanyHistoryService.developments`. 404 if the company does not exist. |

### GET `/api/companies/{companyId}/developments/{developmentId}`

| | |
| --- | --- |
| Handler | `CompanyHistoryController.development` |
| Purpose | One development. The handler loads the company list and filters it. |
| Status | Implemented. |
| Errors | 404 `Development was not found.` Also 404 if the company does not exist, from the list call. |

```json
{
  "id": "00000000-0000-0000-0000-000000000070",
  "developmentType": "OPERATIONAL",
  "status": "OPEN",
  "description": "The board approved a new delivery center in Pune.",
  "attribution": "REPORTED",
  "firstReportedDate": "2026-04-01",
  "updates": [
    {
      "id": "00000000-0000-0000-0000-000000000080",
      "reportedAt": "2026-04-01",
      "summary": "The board approved a new delivery center in Pune.",
      "attribution": "REPORTED",
      "quotes": []
    }
  ],
  "promises": [
    {
      "id": "00000000-0000-0000-0000-000000000020",
      "statement": "We plan to open one office.",
      "relationshipType": "AFFECTS"
    }
  ]
}
```

`status` is `OPEN`, `ONGOING`, `RESOLVED`, or `WITHDRAWN`. `relationshipType` is `AFFECTS`, `ENABLES`, `BLOCKS`, or `CONTRADICTS`. `attribution` is `REPORTED`, `EVIDENCE`, or `INFERRED`, or null.

There is no development write API.

## Associations and impacts

Missing as their own resource. The only read path is `promises` inside a development view. There is no endpoint to add, correct, or remove a promise–development link. Impact direction and impact areas are stored on `company_developments` and are not fields of `DevelopmentView`.

## Quarterly workspace

### GET `/api/companies/{companyId}/quarters/{fiscalYear}/{fiscalQuarter}`

| | |
| --- | --- |
| Handler | `CompanyHistoryController.quarter` |
| Purpose | One period: transcript status, promise events, observations, developments touched in the period, and company assessments whose period starts on that quarter. |
| Path | `fiscalQuarter` must be 1–4. `fiscalYear` is an `int` with no 2000–2100 check on this route. |
| Response | `CompanyWorkspaceService.QuarterView`. |
| Auth | Session. |
| Status | Implemented. |
| Services | `CompanyWorkspaceService.quarter`. |

```json
{
  "companyId": "00000000-0000-0000-0000-000000000001",
  "fiscalYear": 2026,
  "fiscalQuarter": 1,
  "transcriptId": null,
  "extractionStatus": null,
  "extractionError": null,
  "promiseEvents": [],
  "observations": [],
  "developments": [],
  "assessments": []
}
```

A development is included when `firstReportedDate` or any update `reportedAt` falls in the calendar quarter (Q1 January–March, Q2 April–June, Q3 July–September, Q4 October–December, UTC). Company assessments are those whose `periodStart` equals the quarter start. This list is quarterly only.

Errors: 400 `Fiscal quarter must be 1 to 4.` 404 if the company does not exist.

## Reconciliation

### GET `/api/transcripts/{transcriptId}/reconciliation-runs`

| | |
| --- | --- |
| Handler | `ReconciliationRunController.list` |
| Purpose | Read existing runs for one source transcript, newest `startedAt` first. Does not start a run. |
| Response | `List<ReconciliationRunService.RunDetail>`. |
| Auth | Session. |
| Status | Implemented. |
| Services | `ReconciliationRunService.list` → `ReconciliationRunRepository.findByTranscriptIdOrderByStartedAtDesc`, then scans and decisions. |

Errors: 404 `Transcript was not found.`

### GET `/api/reconciliation-runs/{runId}`

| | |
| --- | --- |
| Handler | `ReconciliationRunController.read` |
| Purpose | Read one existing run, including scans and decisions. Does not start a run. |
| Status | Implemented. |
| Services | `ReconciliationRunService.read`. |

Errors: 404 `Reconciliation run was not found.`

### POST `/api/transcripts/{transcriptId}/reconcile`

| | |
| --- | --- |
| Handler | `ReconciliationRunController.retry` |
| Purpose | Start a new reconciliation run with trigger `RETRY`. This always inserts a run. It does not return the previous run unchanged. |
| Response | `RunDetail` for the new run, 200. |
| Auth | Session and CSRF. |
| Status | Implemented. There is no scheduled mode and no initiator user id. |
| Services | `ReconciliationRunService.retry`, then `read`. |

Retry requires `extractionStatus` `EXTRACTED`. Otherwise 409 `Extract the transcript before reconciling.` Unknown transcript is 404.

```json
{
  "id": "00000000-0000-0000-0000-000000000090",
  "companyId": "00000000-0000-0000-0000-000000000001",
  "transcriptId": "00000000-0000-0000-0000-000000000010",
  "extractionRunId": null,
  "fiscalYear": 2026,
  "fiscalQuarter": 1,
  "triggerReason": "RETRY",
  "status": "COMPLETED",
  "errorDetail": null,
  "startedAt": "2026-11-26T00:00:00Z",
  "finishedAt": "2026-11-26T00:00:02Z",
  "statementsConsidered": 1,
  "candidatesRetrieved": 0,
  "acceptedCount": 1,
  "unrelatedCount": 0,
  "uncertainCount": 0,
  "createdCount": 1,
  "skippedCount": 0,
  "failureCount": 0,
  "scans": [
    {
      "direction": "BACKWARD",
      "transcriptId": "00000000-0000-0000-0000-000000000010",
      "fiscalYear": 2026,
      "fiscalQuarter": 1
    }
  ],
  "decisions": [
    {
      "kind": "PROMISE",
      "statementReferenceId": "00000000-0000-0000-0000-000000000030",
      "outcome": "NEW_PROMISE",
      "targetId": "00000000-0000-0000-0000-000000000020",
      "candidateCount": 0,
      "reason": null,
      "fiscalYear": 2026,
      "fiscalQuarter": 1
    }
  ]
}
```

`triggerReason` is `TRANSCRIPT_EXTRACTED` when extraction started the run, and `RETRY` for this endpoint. `extractionRunId` is null on retry. `status` is `RUNNING`, `COMPLETED`, or `FAILED`. Decision `kind` is `PROMISE` or `DEVELOPMENT`.

A run started by extraction is not returned by the extract call. Read it with the list or get-by-id endpoints.

## Assessments

### GET `/api/companies/{companyId}/assessments`

| | |
| --- | --- |
| Handler | `CompanyHistoryController.assessments` |
| Purpose | Every stored quarterly company assessment, all versions. |
| Response | `List<CompanyHistoryService.AssessmentView>`. |
| Auth | Session. |
| Status | Implemented for quarterly rows. Annual assessments are not generated and have no endpoint. `reviewStatus` is stored and is not in this response. |
| Services | `CompanyHistoryService.quarterlyAssessments`, including `CompanyAssessmentInputRepository`. |

```json
[
  {
    "id": "00000000-0000-0000-0000-0000000000a0",
    "assessmentType": "QUARTERLY",
    "periodStart": "2026-01-01",
    "periodEnd": "2026-03-31",
    "version": 1,
    "summary": "There is not enough evidence to assess this company for the quarter.",
    "businessDirection": null,
    "keyChanges": null,
    "inferredMeaning": null,
    "risks": null,
    "opportunities": null,
    "insufficientEvidence": true,
    "generatedAt": "2026-11-26T00:00:00Z",
    "regenerationReason": "Generated from FY2026 Q1 transcript.",
    "triggerTranscriptId": "00000000-0000-0000-0000-000000000010",
    "supersededVersion": null,
    "inputs": [{ "inputType": "STATEMENT", "inputId": "00000000-0000-0000-0000-000000000030" }]
  }
]
```

`insufficientEvidence` is true only when `summary` equals `There is not enough evidence to assess this company for the quarter.` `inputType` is `DEVELOPMENT`, `DEVELOPMENT_UPDATE`, `PROMISE`, `PROMISE_EVENT`, `PROGRESS_OBSERVATION`, `PROMISE_ASSESSMENT`, `STATEMENT`, or `EVIDENCE`.

Promise assessments have no collection endpoint. They are nested in `GET /api/promises/{promiseId}`.

There is no endpoint that asks the model to assess a quarter by itself. Assessment runs inside extraction and `POST …/reconcile`.

## Activity and audit

### POST `/api/feedback`

| | |
| --- | --- |
| Handler | `AnalystFeedbackController.add` |
| Purpose | Append analyst feedback on a promise, development, or assessment. Does not change the target record. |
| Request | `FeedbackRequest`: `entityType`, `entityId`, `feedbackType`, `body`, all required. |
| Response | `FeedbackResponse`, 200. |
| Auth | Session and CSRF. The author is the signed-in user. |
| Status | Implemented. |
| Services | `AnalystFeedbackService.addFeedback`. |

`entityType`: `PROMISE`, `COMPANY_DEVELOPMENT`, `PROMISE_ASSESSMENT`, `COMPANY_ASSESSMENT`. `feedbackType`: `DISAGREEMENT`, `CORRECTION`, `ADDITIONAL_CONTEXT`, `APPROVAL`. The target row must exist.

```json
{
  "id": "00000000-0000-0000-0000-0000000000b0",
  "entityType": "PROMISE",
  "entityId": "00000000-0000-0000-0000-000000000020",
  "feedbackType": "ADDITIONAL_CONTEXT",
  "body": "Management repeated this in the appendix.",
  "source": "ANALYST",
  "createdAt": "2026-11-26T00:00:00Z",
  "updatedAt": "2026-11-26T00:00:00Z"
}
```

Errors: 400 `Entity type is not supported.`, `Feedback type is not supported.`, or `Feedback text is required.` 404 `The record was not found.`

### GET `/api/feedback`

| | |
| --- | --- |
| Handler | `AnalystFeedbackController.list` |
| Query | `entityType`, `entityId`. Both required. |
| Purpose | Feedback written by the signed-in user for that target, oldest first. Other authors are omitted. |
| Status | Implemented. |
| Services | `AnalystFeedbackService.listFeedback` → `findByUser_IdAndEntityTypeAndEntityIdOrderByCreatedAtAsc`. |

### PUT `/api/feedback/{feedbackId}`

| | |
| --- | --- |
| Handler | `AnalystFeedbackController.edit` |
| Request | `FeedbackEditRequest`: `feedbackType`, `body`. |
| Purpose | Replace the type and body of the caller’s own feedback. |
| Status | Implemented. |
| Errors | 404 `Feedback was not found.` for a missing id or another user’s row. |

### POST `/api/assessment-overrides`

| | |
| --- | --- |
| Handler | `AnalystFeedbackController.addOverride` |
| Purpose | Append an analyst override. The assessment row is not updated. |
| Request | `OverrideRequest`. |
| Response | `OverrideResponse`, 200, including `author`. |
| Status | Implemented. |
| Services | `AnalystFeedbackService.addOverride`. |

`targetType` is `PROMISE_ASSESSMENT` or `COMPANY_ASSESSMENT`. A promise override may set `note`, `progress`, `outcome`, and `lifecycleStatus`, and must set at least one. A company override may set `note`, `summary`, `businessDirection`, `keyChanges`, `risks`, and `opportunities`, and must set at least one. Sending the other side’s fields is 400.

Errors include `Only a promise assessment or a company assessment can be overridden.`, `Progress is not a supported value.`, `Outcome is not a supported value.`, `Lifecycle is not a supported value.`, `An override needs a note or a structured value.`, and `The record was not found.`

### GET `/api/assessment-overrides`

| | |
| --- | --- |
| Handler | `AnalystFeedbackController.listOverrides` |
| Query | `targetType`, `targetId`. |
| Purpose | Every author’s overrides for that target, oldest first. Unlike feedback, this is not limited to the caller. |
| Status | Implemented. |
| Services | `AssessmentOverrideRepository.findForTarget`. |

There is no general audit-log endpoint. Reconciliation runs are the durable processing log. `legacy_migration_notes` has no API.

## System

`/error` is public and is Spring’s error dispatch, not a product endpoint. No actuator, health, or metrics controller is present. No scheduled jobs are declared.
