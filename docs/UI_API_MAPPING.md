> **Earlier note.** The current system is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). This file is product history or a point-in-time audit. Where it disagrees with the handbook, follow the handbook.

# UI to API mapping

Each row is a control or screen in `frontend/src` and the backend route it actually calls. “Missing” means no controller implements that capability. Paths are the ones in source, not a wishlist.

Session bootstrap on every signed-in page: `GET /api/auth/me`. CSRF before every POST and PUT: `GET /api/auth/csrf`.

| UI | Method and path | Result |
| --- | --- | --- |
| Login form | `POST /api/auth/login` | Implemented. Body `username`, `password` |
| Sign out | `POST /api/auth/logout` | Implemented. 204 |
| Companies list | `GET /api/companies` | Implemented |
| Open a company | `GET /api/companies/{companyId}` | Implemented. Quarters follow stored transcripts |
| All historical promises | `GET /api/companies/{companyId}/promises` | Implemented. A 404 is shown as `promiseError` and does not clear the ledger |
| Promise search on the company page | None | Browser filter of the promise payload |
| Refresh on the company page | Repeats the company GET, the promises GET, and child GETs | Does not start reconciliation |
| Open FY quarter research | `GET /api/companies/{companyId}/quarters/{fiscalYear}/{fiscalQuarter}` | Implemented |
| Quarter company name | `GET /api/companies` and a client-side find | Implemented. No `GET /api/companies/{id}` on this page |
| Quarter transcript body | `GET /api/transcripts/{transcriptId}` | Implemented when the workspace has a transcript id |
| Quarter search | None | Browser filter of events and observations |
| Extract | `POST /api/transcripts/{transcriptId}/extract` | Implemented. Shown when status is `NOT_EXTRACTED` |
| Retry reconciliation | `POST /api/transcripts/{transcriptId}/reconcile` | Implemented. Starts a new run. Does not read an existing run |
| Reconciliation history | Not called | `GET /api/transcripts/{id}/reconciliation-runs` and `GET /api/reconciliation-runs/{id}` exist |
| Quarter promise events | Fields of the quarter GET | No separate event API |
| Quarter observations | Fields of the quarter GET | Same rows as the promise timeline. No second write |
| Quarter developments | Fields of the quarter GET | Also listed for the whole company by the developments GET |
| Quarter assessment | Fields of the quarter GET | Company assessments whose period starts that quarter |
| Company developments section | `GET /api/companies/{companyId}/developments` | Implemented |
| Open a development | `GET /api/companies/{companyId}/developments/{developmentId}` | Implemented |
| Company assessments section | `GET /api/companies/{companyId}/assessments` | Implemented. All versions |
| Promise page | `GET /api/promises/{promiseId}` | Implemented. Events, observations, assessments, legacy evidence |
| Transcript page | `GET /api/transcripts/{transcriptId}` | Implemented |
| Transcript refresh | Same GET | Does not extract or reconcile |
| Upload PDF | `POST /api/transcripts/pdf` | Implemented. Fields `companyTicker`, `fiscalYear`, `fiscalQuarter`, `file` |
| Paste transcript text | Not called | `POST /api/transcripts` exists |
| Feedback load | `GET /api/feedback?entityType&entityId` | Implemented. Caller’s rows only |
| Feedback create | `POST /api/feedback` | Implemented |
| Feedback edit | `PUT /api/feedback/{feedbackId}` | Implemented |
| Override load | `GET /api/assessment-overrides?targetType&targetId` | Implemented. All authors |
| Override create | `POST /api/assessment-overrides` | Implemented. Does not change the assessment row |
| Statement reference browser | Not called | No endpoint |
| Promise or development edit form | Not called | No write endpoint. Changes happen inside extract and reconcile |
| Dashboard | No route | No endpoint |
| Settings | No route | No endpoint |
| Research activity | No route | No endpoint |
| Company activity | No route | No endpoint. Feedback is per entity |
| Annual assessment | Not shown | Not generated. Do not label the quarterly payload as annual |
| Watchlist | No route | No endpoint |
| Pagination | Not shown | No query parameters on any list |

## Capabilities the UI needs that the API does not have

- A company-wide activity list.
- A cross-company dashboard.
- User settings.
- A statement-reference query by company or period.
- A write path for an analyst to change a promise, development, or impact without uploading a transcript. Feedback and overrides record a note. They do not change the ledger row.
- Withdrawn and closed promise events on the quarter payload. They are on `GET /api/promises/{id}` only.
- Impact direction, impact areas, link explanation, and link confidence on the development payload. The columns exist. `DevelopmentView` does not return them.
- `review_status` on company assessments. The column exists. `AssessmentView` does not return it.

## Capabilities the API has that the UI does not use

- `POST /api/transcripts` for raw text.
- `GET /api/transcripts/{id}/reconciliation-runs`.
- `GET /api/reconciliation-runs/{id}`.
- Legacy `evidence` on the promise payload, if any rows exist. The page can render the array. Nothing in the UI creates those rows.
