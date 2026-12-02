> Detail for the handbook. If this page and the handbook disagree, follow [../PROMISE_LEDGER_HANDBOOK.md](../PROMISE_LEDGER_HANDBOOK.md).

# Analyst feedback, overrides, and the UI

## Trigger

A signed-in user opens a company or a promise and submits a feedback or override form. The forms are on the pages. They are not a separate screen.

## Feedback path

1. `FeedbackPanel` calls `GET /api/feedback?entityType=&entityId=` and `POST /api/feedback`.
2. `AnalystFeedbackController` passes `principal.getUsername()` into `AnalystFeedbackService`.
3. The service loads `users` by username. A blank or unknown user is 401 "Authentication is required."
4. The entity must exist. A missing promise, development, or assessment is 404.
5. The row is inserted into `analyst_feedback` with `source=ANALYST`. Types are `DISAGREEMENT`, `CORRECTION`, `ADDITIONAL_CONTEXT`, and `APPROVAL`. Entity types are `PROMISE`, `COMPANY_DEVELOPMENT`, `PROMISE_ASSESSMENT`, and `COMPANY_ASSESSMENT`.
6. `GET` returns only the signed-in author's rows. Another user's id on `PUT /api/feedback/{id}` is 404 "Feedback was not found." The author can change type and body. The edit updates that row. It is not a second history row.

Feedback is not copied into prompts. `AnalystFeedbackApiTests` checks that a later assessment payload does not contain the note.

## Override path

1. `OverridePanel` calls `GET /api/assessment-overrides?targetType=&targetId=` and `POST /api/assessment-overrides`.
2. Targets are `PROMISE_ASSESSMENT` and `COMPANY_ASSESSMENT`.
3. Promise fields are `note`, `progress`, `outcome`, and `lifecycleStatus`. Company fields are `note`, `summary`, `businessDirection`, `keyChanges`, `risks`, and `opportunities`. A promise override that includes company text is rejected, and the reverse is rejected. At least one note or structured value is required.
4. Each post inserts an `assessment_overrides` row. `GET` returns every author's rows for that target, ordered by `created_at`.
5. The AI row's explanation, summary, and status stay as generated. A later extract that creates version 2 does not copy the override onto that new row. Version 1 still has its override history.

## UI path

| Route | Page | What it loads |
| --- | --- | --- |
| `/login` | `LoginPage` | none until submit |
| `/companies` | `CompaniesPage` | `GET /api/companies` |
| `/companies/:companyId` | `CompanyPage` | company ledger, then developments and quarterly assessments |
| `/transcripts/upload` | `UploadTranscriptPage` | `POST /api/transcripts` or `POST /api/transcripts/pdf` |
| `/transcripts/:transcriptId` | `TranscriptPage` | `GET /api/transcripts/{id}` |
| `/promises/:promiseId` | `PromisePage` | `GET /api/promises/{id}`, then feedback and overrides |

`CompanyPage` section links are in-page: Transcripts, Promises, Company developments, Quarterly assessment. Promise links go to `/promises/{id}`. Source quotes link to `/transcripts/{id}`.

`PromisePage` shows the legacy record status (`promises.status`: Unassessed, Delivered, Missed, Expired, Partial) separately from lifecycle, progress, and outcome. Those are different columns. An assessment lifecycle of `ACTIVE` is not the promise lifecycle. The promise lifecycle check does not allow `ACTIVE`.

`StatePanel` covers loading, empty, and error. Extra JSON fields are ignored by the pages. List fields on the promise page use `?? []` so an older API response does not crash the screen.

The company developments and assessments sections return "No static resource api/companies/{id}/..." when the API process was started before those routes existed. Restart the API. That 404 is not a UI bug.

## Classes

| Class | Role |
| --- | --- |
| `AnalystFeedbackController` | HTTP and the signed-in username |
| `AnalystFeedbackService` | Author checks, validation, inserts |
| `AnalystFeedback`, `AssessmentOverride` | JPA entities for V13 |
| `CompanyHistoryService` | Read model for developments and quarterly assessments |
| `PromiseQueryService` | Promise detail, events, observations, assessments, quotes |
| `frontend/src/components/FeedbackPanel.tsx` | Private feedback form |
| `frontend/src/components/OverridePanel.tsx` | Override form |
| `frontend/src/components/CompanyDevelopments.tsx` | Development list |
| `frontend/src/components/CompanyAssessments.tsx` | Quarterly company assessments |
| `frontend/src/components/SourceQuotes.tsx` | Quote links |

## Verify

`AnalystFeedbackApiTests` covers author privacy, overrides leaving the AI text in place, and a new AI version that does not inherit the override. `CompanyHistoryApiTests` covers the read APIs. `frontend` vitest covers `CompanyPage.test.tsx` and `PromisePage.test.tsx`. None of those were re-run for this guide. The UI was not clicked while writing it.

## Not implemented

A reviewer's ability to read another analyst's feedback. Moderation, notifications, and a half-year or annual section on the page.
