> **Earlier note.** The current system is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md). This file is product history or a point-in-time audit. Where it disagrees with the handbook, follow the handbook.

# Frontend API audit

Source: `frontend/src` pages, `App.tsx`, `api/client.ts`, and components. No production component imports mock data. Tests mock `fetch`. This audit did not redesign the UI.

## Client

`apiGet` sends cookies and parses `ProblemDetail.detail`. `apiMutate` and `apiUpload` first call `GET /api/auth/csrf`, then send `X-XSRF-TOKEN`. A 403 clears the cached token. `POST` and `PUT` that return 204 yield null. The Vite dev server proxies `/api` to `http://localhost:8080`.

## Routes

| Path | Page | Guard |
| --- | --- | --- |
| `/login` | `LoginPage` | Public |
| `/companies` | `CompaniesPage` | Session. Otherwise redirect to `/login` |
| `/companies/:companyId` | `CompanyPage` | Session |
| `/companies/:companyId/quarters/:fiscalYear/:fiscalQuarter` | `QuarterPage` | Session |
| `/companies/:companyId/developments/:developmentId` | `DevelopmentPage` | Session |
| `/transcripts/upload` | `UploadTranscriptPage` | Session |
| `/transcripts/:transcriptId` | `TranscriptPage` | Session |
| `/promises/:promiseId` | `PromisePage` | Session |
| Any other path | Redirect to `/companies` | |

Quarter and development routes are registered before the company route so they are not captured by `:companyId`.

## Navigation

`AppShell` is on every signed-in page. The sidebar has two links: Companies (`/companies`) and Upload transcript (`/transcripts/upload`). The top bar shows the username and Sign out, which calls `POST /api/auth/logout`.

Pages that pass crumbs show `Companies / {ticker}` or `Companies / {ticker} / FY{year} Q{quarter}`. The title sits in a sticky context bar.

There is no Dashboard, Research Activity, or Settings route. There is no company sub-navigation for Overview, All Promises, Developments, Assessments, and Activity as separate routes. Those blocks are sections on the company page, except activity, which does not exist. Quarterly research is one page, not tabs.

## Pages and calls

| Screen | Calls | States |
| --- | --- | --- |
| Login | `POST /api/auth/login`. Session bootstrap is `GET /api/auth/me` | Submitting disables the button. Failed login shows the error detail |
| Companies | `GET /api/companies` | Loading, error, empty list |
| Upload | `GET /api/companies`, then `POST /api/transcripts/pdf` | Submit disabled while uploading or when the company list is empty. Validation errors from the API are shown |
| Company | `GET /api/companies/{id}`, then `GET /api/companies/{id}/promises`. Child components load developments and assessments | Ledger error replaces the page. Promise-list error does not. Refresh reloads these GETs and bumps a token so children reload. Search filters the promise list in the browser |
| Quarter | `GET /api/companies`, `GET /api/companies/{id}/quarters/{year}/{quarter}`, then `GET /api/transcripts/{id}` when a transcript id is present | Loading, could not load, no transcript, not extracted, processing, failed, completed with no promise events. Search filters events and observations in the browser |
| Development | `GET /api/companies/{companyId}/developments/{developmentId}` | Loading and error. Timeline of updates and related promises. `FeedbackPanel` |
| Promise | `GET /api/promises/{id}` | Loading and error. Events, observations, and assessments use empty arrays when missing. `FeedbackPanel` and `OverridePanel` |
| Transcript | `GET /api/transcripts/{id}` | Loading, error, refresh via the same GET |

`CompanyDevelopments` calls `GET /api/companies/{id}/developments`. The description links to the development route. `CompanyAssessments` calls `GET /api/companies/{id}/assessments` and shows version, generated time, regeneration reason, superseded version, and input types.

`TranscriptQuarter` shows the quarter’s promises from the transcript payload. When status is `NOT_EXTRACTED` it posts `POST /api/transcripts/{id}/extract`. When status is `EXTRACTED` it posts `POST /api/transcripts/{id}/reconcile` and then shows a pending state. It does not call `GET /api/transcripts/{id}/reconciliation-runs`.

`FeedbackPanel` loads `GET /api/feedback?entityType&entityId`, posts `POST /api/feedback`, and puts `PUT /api/feedback/{id}`. `OverridePanel` loads `GET /api/assessment-overrides?targetType&targetId` and posts `POST /api/assessment-overrides`.

`SourceQuotes` prints speaker, role, and source location when the quote has them. The fiscal-period link goes to `/transcripts/{id}`.

## Hardcoded data and dead controls

Company names and promises come from the API. The frontend does not embed the five tickers as the data source. Search boxes and disabled buttons are real controls. Extract, retry, refresh, sign out, feedback, and override call the endpoints above.

No component calls a reconciliation-run GET. No component posts plain-text `POST /api/transcripts`. Upload is PDF only. The text endpoint exists and is unused by the UI.

`PromiseDetail.speaker` is displayed only if present. The backend currently always returns null. Speaker on a quote still renders.

## Loading, empty, and error coverage

Company, companies, quarter, transcript, promise, development, and login have a loading or error path. The quarter page distinguishes no transcript, not extracted, processing, failed, and extracted-with-no-events. The company promise section has its own error so a 404 on `/promises` still shows transcripts.

Gaps in state handling:

- Retry does not show the run status, counts, or error detail. It only flips a local pending flag.
- Failed reconciliation after a successful extract is invisible on the page.
- Development and promise pages do not have a dedicated empty timeline state beyond rendering no rows.
- There is no not-run assessment state beyond the assessment component rendering an empty list. The quarter page does describe an assessment that has not been run when the list is empty.
- Refresh on the company page does not reload the quarter route if it is not mounted. The quarter page’s `TranscriptQuarter` is given `refreshToken={0}`, so a company-page refresh token does not apply there.

## Proposed navigation, not built

Sidebar: Dashboard, Companies, Research Activity, Transcript Ingestion, Settings.

| Item | In the app | API that could back it |
| --- | --- | --- |
| Dashboard | Missing | No cross-company summary endpoint |
| Companies | Present | `GET /api/companies` |
| Research Activity | Missing | No activity feed. Feedback and runs are per record |
| Transcript Ingestion | Present as Upload transcript | `POST /api/transcripts/pdf` |
| Settings | Missing | No settings API. Demo user and model choice are server configuration |

Company workspace: Overview, Quarterly Research, All Promises, Company Developments, Company Assessments, Company Activity.

| Item | In the app | API |
| --- | --- | --- |
| Overview | The company page header and quarter cards. Quarter cards are per stored transcript, not the company-wide promise list | `GET /api/companies/{id}` |
| Quarterly Research | Link from a quarter card to the quarter route | `GET …/quarters/{year}/{quarter}` |
| All Promises | Section “All historical promises” | `GET …/promises` |
| Company Developments | Section | `GET …/developments` |
| Company Assessments | Section | `GET …/assessments` |
| Company Activity | Missing | Feedback is per promise or development, not a company feed. No company activity endpoint |

Quarterly research: Overview, Promise Activity, Progress Updates, Company Developments, Transcript and Evidence, Assessment, Reconciliation History.

| Item | In the app | API |
| --- | --- | --- |
| Overview | The quarter header and status panels | Quarter GET plus transcript GET |
| Promise Activity | Events of type created, reaffirmed, revised | `promiseEvents` on the quarter payload. Withdrawn and closed events are absent |
| Progress Updates | Observations section. Links to the promise | `observations` on the quarter payload |
| Company Developments | Developments whose report date falls in the quarter | `developments` on the quarter payload |
| Transcript and Evidence | `TranscriptQuarter` shows text and promises. Statement references are not a section | Transcript GET. Statement quotes are not listed except where a record embeds them |
| Assessment | Company assessment for that quarter | `assessments` on the quarter payload. Promise assessments are on the promise page |
| Reconciliation History | Missing | `GET /api/transcripts/{id}/reconciliation-runs` is implemented and unused |

Building that navigation is out of scope for this task. The missing screens are missing because the routes and clients were not written, not because every backing endpoint is missing. Dashboard, settings, company activity, and a statement-reference browser have no endpoint. Reconciliation history has an endpoint and no screen.
