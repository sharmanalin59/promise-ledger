# PromiseLedger

PromiseLedger is a local research tool that stores earnings-call transcripts for five companies and tracks what management said it would do.

The document that explains the project from beginning to end is [docs/implementation/PROMISE_LEDGER_HANDBOOK.md](docs/implementation/PROMISE_LEDGER_HANDBOOK.md). This file is the introduction and the setup guide.

## What the running app does

- Sign in with a username and password. The demo account is `demo` / `demo` when that account is enabled.
- List the five seeded companies: KPIT Technologies, Coforge, Newgen Software, Persistent Systems, and LTIMindtree.
- Store one transcript per company, fiscal year, and calendar quarter, including a PDF of at most 10 MB.
- Send that transcript to one language-model provider. Gemini is the default. Claude, Ollama, and Grok can be selected. The server checks the JSON before it saves anything.
- Keep the quotes, the promises taken from the model's promise list, and then reconcile statement categories into events, progress, and company developments.
- Show quarterly assessments, analyst feedback, and append-only overrides. An override does not replace the generated text.
- Show reconciliation runs for one company and, on the activity page, across the companies the UI can see.

## What it does not do

Credibility scores, automatic checks against financial statements or filings, a message queue, scheduled ingestion, roles, payments, and a deployment pipeline are not in this repository. Older notes under `docs/` describe some of those as future ideas. Do not treat them as features of the running app.

A fiscal quarter here is a calendar quarter (Q1 is January–March), not an Indian fiscal year.

## Tech stack

| Layer | What runs |
| --- | --- |
| API | Java 21, Spring Boot 4.1.1, one process on port 8080 |
| UI | React 19, TypeScript, Vite 6, no Tailwind, port 5173 |
| Database | PostgreSQL 16 with pgvector, Flyway V1–V15 |
| Model | Gemini by default (`gemini-2.5-flash`). Also Claude, Ollama, or Grok |
| Local extras | Docker Compose for Postgres and LocalStack Secrets Manager |

## Implementation guide

Read the handbook first. Extra local notes are in [docs/LOCAL_DEVELOPMENT.md](docs/LOCAL_DEVELOPMENT.md). The older multi-file guide is [docs/implementation/README.md](docs/implementation/README.md). Rules for coding agents are in [AGENTS.md](AGENTS.md).

## Running Locally

Prerequisites: JDK 21 or newer (`JAVA_HOME` set) and Docker. Maven is not required; the backend ships with the Maven wrapper.

Start PostgreSQL and LocalStack (from the repository root):

```powershell
docker compose up -d --wait
```

PostgreSQL 16 listens on host port 5432 and includes the pgvector extension. Flyway creates the tables and enables the extension. LocalStack listens on `http://localhost:4566` and runs Secrets Manager only. Its data is kept in the `localstack-data` volume. Stop the stack with `docker compose down`. Reset LocalStack data with `docker compose down` and then `docker volume rm promise-ledger_localstack-data`. Reset PostgreSQL data with `docker compose down` and then `docker volume rm promise-ledger_postgres-data`. Jenkins is not part of this compose file.

If port 5432 is already in use, choose another host port and use the same value when starting the backend:

```powershell
$env:DB_PORT = "5433"
docker compose up -d --wait
```

Run the tests (from `backend/`; Docker must be running because tests start their own PostgreSQL 16 container with pgvector). Provider calls are stubbed, so the suite does not need a live language-model key:

```powershell
.\mvnw.cmd test
```

The same command is the migration check for a clean checkout. Flyway applies every migration to the empty Testcontainers database, including the pgvector extension.

Start the backend (from `backend/`). It applies the Flyway migrations and listens on `http://localhost:8080`:

```powershell
.\mvnw.cmd spring-boot:run
```

Database settings are read from `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, and `DB_PASSWORD`. The defaults match `docker-compose.yml` (`localhost:5432`, database `promiseledger`) and are for local development only.

### One-time import from an old MySQL volume

The application database is PostgreSQL 16 with pgvector. Rows that were stored in the previous MySQL database are not copied automatically. Export them before that container is removed. The volume `promise-ledger_mysql-data` is left in place.

From the repository root, with the MySQL container still running:

```powershell
.\scripts\export-mysql-data.ps1 -OutDir mysql-export
docker compose up -d --wait
cd backend
.\mvnw.cmd spring-boot:run
```

Stop the backend after it has applied the migrations, then load and check the export:

```powershell
cd ..
.\scripts\import-postgres-data.ps1 -InDir mysql-export -ConfirmDatabase promiseledger
.\scripts\verify-postgres-data.ps1
```

The import replaces the seeded companies with the exported rows, so transcript and promise ids still point at the original companies. It refuses to run unless `-ConfirmDatabase` is exactly the target database name, and it refuses a container or database whose name looks like production. It also refuses a remote Docker endpoint and a container that is not this repository's Compose PostgreSQL service. It then fills each transcript hash, sets `discovered_at` from `created_at`, and runs `map_legacy_promises()` so copied promises get the same mapping as an in-place upgrade. That mapping is described in `docs/08_DOMAIN_SCHEMA.md`. The verifier prints row counts and the company list, and it fails if a child row has no parent or a ticker, username, or company quarter is duplicated. `mysql-export` contains your data; do not commit it.

If the MySQL container is already gone, start it once from the old volume and export from that container:

```powershell
docker run -d --name promise-ledger-mysql-export -e MYSQL_DATABASE=promiseledger -e MYSQL_USER=promiseledger -e MYSQL_PASSWORD=promiseledger -e MYSQL_ROOT_PASSWORD=promiseledger-root -v promise-ledger_mysql-data:/var/lib/mysql mysql:8.4
docker exec promise-ledger-mysql-export mysqladmin --user=promiseledger --password=promiseledger ping --wait
.\scripts\export-mysql-data.ps1 -Container promise-ledger-mysql-export
docker rm -f promise-ledger-mysql-export
```

Promise extraction uses one language-model provider, selected with `LLM_PROVIDER`. The default is `gemini`, so the Gemini API key is the one used unless you switch. Set the variable to `claude`, `ollama`, or `grok` to switch. The extraction steps, database, and UI stay the same. When Secrets Manager is on, the provider key is read from there first. The environment variable is used only when that secret is missing. A connection or permission failure is logged without the key and stops startup; it is not replaced by the environment variable. With Secrets Manager off, the environment variable is the only source. Do not commit keys.

Promise reconciliation stores a 768-dimension embedding per promise in pgvector. The model defaults to `gemini-embedding-001` and uses the Gemini key. Set `EMBEDDINGS_ENABLED=false` to keep structured search only. The vector distance ranks candidates; it does not decide whether two statements are the same promise. Details are in `docs/08_DOMAIN_SCHEMA.md`.

### Local secrets

The default Spring profile leaves Secrets Manager off, so tests and a plain `spring-boot:run` still use environment variables. The `local` profile reads keys from LocalStack. The `prod` profile reads the same secret names from real AWS using the default credential chain, which on EC2 is the instance role. No access keys are stored in source or in the profile files.

Copy `local-secrets.env.example` to `local-secrets.env` (ignored by Git) and replace the placeholders, or export the same variables in the shell. Then provision LocalStack. The script prints secret names only.

```powershell
docker compose up -d --wait
.\scripts\provision-localstack-secrets.ps1
$env:AWS_ACCESS_KEY_ID = "test"
$env:AWS_SECRET_ACCESS_KEY = "test"
$env:AWS_REGION = "us-east-1"
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

`test` / `test` are dummy credentials for LocalStack's API only. They are not real AWS keys. Secret values are plain strings, not JSON. The default secret names are `promise-ledger/anthropic-api-key`, `promise-ledger/gemini-api-key`, and `promise-ledger/xai-api-key`.

Production starts with `--spring.profiles.active=prod` and no endpoint override. Give the EC2 role `secretsmanager:GetSecretValue` on only those three secrets, for example:

```json
{
  "Effect": "Allow",
  "Action": "secretsmanager:GetSecretValue",
  "Resource": [
    "arn:aws:secretsmanager:REGION:ACCOUNT:secret:promise-ledger/anthropic-api-key-*",
    "arn:aws:secretsmanager:REGION:ACCOUNT:secret:promise-ledger/gemini-api-key-*",
    "arn:aws:secretsmanager:REGION:ACCOUNT:secret:promise-ledger/xai-api-key-*"
  ]
}
```

If extraction returns `503` while the `local` profile is active, the selected secret is missing and the matching environment variable is empty, or LocalStack is not running on port 4566. A missing secret alone falls back to that environment variable. A connection or permission error does not: startup fails and the log names the secret id, not the key. If the backend tries to reach real AWS while you meant to use LocalStack, the `local` profile is not active, so `app.secrets.endpoint` is empty. If Docker reports `read-only file system` while extracting the LocalStack image, restart Docker Desktop and run `docker compose up -d localstack` again. That failure comes from a long path inside the image, and the backend tests do not need LocalStack.

| `LLM_PROVIDER` | What you must set | Default model | Default base URL |
|---|---|---|---|
| `claude` | `ANTHROPIC_API_KEY` | `CLAUDE_MODEL` = `claude-sonnet-5-5` | `https://api.anthropic.com` |
| `gemini` | `GEMINI_API_KEY` | `GEMINI_MODEL` = `gemini-2.5-flash` | `https://generativelanguage.googleapis.com` |
| `ollama` | Ollama running locally, with the model pulled | `OLLAMA_MODEL` = `llama3.1` | `http://localhost:11434` |
| `grok` | `XAI_API_KEY` | `XAI_MODEL` = `grok-4` | `https://api.x.ai` |

Each provider also accepts `*_TIMEOUT` (default `120s`) and `*_MAX_TOKENS` (default `16000`): `CLAUDE_TIMEOUT`, `GEMINI_TIMEOUT`, `OLLAMA_TIMEOUT`, `XAI_TIMEOUT`, and the matching `*_MAX_TOKENS` variables. Override a base URL with `CLAUDE_BASE_URL`, `GEMINI_BASE_URL`, `OLLAMA_BASE_URL`, or `XAI_BASE_URL`.

### Logs

Transcript storage and promise extraction log with SLF4J. A stored transcript line includes `transcriptId`, ticker, quarter, and character count. An extraction line includes `transcriptId`, `runId`, `provider`, `model`, `stage`, and `status`. Follow one extraction by searching for its `runId`.

`INFO` marks stored, started, provider response, accepted validation, and completed. `WARN` marks a rejected upload, a rejected model response, or a provider timeout. `ERROR` marks a provider failure or a database failure and includes the stack trace. This build does not retry a provider call. Token counts are not logged, because the provider adapters do not return them. Logs do not include API keys, transcript text, prompts, or model response bodies.

The default level is `INFO`. The `local` profile sets extraction and transcript logging to `DEBUG`, which adds validation error paths. Production stays at `INFO`. Override one package without editing files:

```powershell
$env:LOGGING_LEVEL_COM_PROMISELEDGER_EXTRACTION = "DEBUG"
```

A missing cloud API key makes extraction return `503`. If Ollama is selected but not running, extraction returns `502` and tells you to start Ollama and pull the configured model. Ollama is not required when another provider is selected.

Gemini and xAI calls can be billed. Ollama runs on your machine and does not use those APIs.

```powershell
$env:LLM_PROVIDER = "ollama"
ollama pull llama3.1
.\mvnw.cmd spring-boot:run
```

Claude settings (needed only when `LLM_PROVIDER` is `claude`; set them in the environment or in Secrets Manager, never in committed files):

| Variable | Default | Purpose |
|---|---|---|
| `ANTHROPIC_API_KEY` | none | Claude API key. Without it, extraction returns `503`. |
| `CLAUDE_MODEL` | `claude-sonnet-5-5` | Model ID. |
| `CLAUDE_CONNECT_TIMEOUT` | `10s` | Maximum time to establish the connection. |
| `CLAUDE_TIMEOUT` | `120s` | Maximum time to wait for each Claude reply. |
| `CLAUDE_MAX_TOKENS` | `16000` | Maximum reply length, sent as `max_tokens`. |
| `CLAUDE_MAX_ATTEMPTS` | `3` | Attempts per extract call, including the first. Only timeouts, connection failures, 408, 429, and 5xx are retried. |
| `CLAUDE_RETRY_INITIAL_BACKOFF` | `500ms` | First retry wait before jitter. |
| `CLAUDE_RETRY_MAX_BACKOFF` | `5s` | Cap on backoff and on `Retry-After`. |
| `CLAUDE_CIRCUIT_FAILURE_THRESHOLD` | `5` | Consecutive provider failures that open the circuit. |
| `CLAUDE_CIRCUIT_OPEN_DURATION` | `30s` | How long the open circuit rejects calls. |
| `CLAUDE_MAX_CONCURRENT_CALLS` | `4` | Provider calls allowed in flight. |
| `CLAUDE_CONCURRENCY_WAIT` | `5s` | How long a call waits for a free slot before `503`. |
| `CLAUDE_MAX_INPUT_TOKENS` | `100000` | Estimated input limit. Oversized transcripts are rejected before the HTTP call. |
| `CLAUDE_INPUT_USD_PER_MILLION` | `3` | Price used only to estimate input cost. |
| `CLAUDE_OUTPUT_USD_PER_MILLION` | `15` | Price used only to estimate output cost. |

The automated tests mock Claude and need no API key. One optional test calls the real Claude API (and incurs API charges); it runs only when both variables are set:

```powershell
$env:ANTHROPIC_API_KEY = "<your key>"
$env:CLAUDE_LIVE_TEST = "true"
.\mvnw.cmd test -Dtest=ClaudeLiveExtractionTests
```

On networks that intercept HTTPS, Java may fail with `PKIX path building failed`. On Windows, add `"-DargLine=-Djavax.net.ssl.trustStoreType=Windows-ROOT"` to the test command so the test JVM trusts the Windows certificate store.

Demo login account (created at startup if missing; local defaults only — change the password outside local use):

| Variable | Default |
|---|---|
| `DEMO_USER_ENABLED` | `true` |
| `DEMO_USERNAME` | `demo` |
| `DEMO_PASSWORD` | `demo` |

Passwords are stored as BCrypt hashes. The session cookie is `JSESSIONID` (HttpOnly, SameSite=Lax). Set `SESSION_COOKIE_SECURE=true` behind HTTPS.

### Frontend

From `frontend/` (Node 20+):

```powershell
npm install
npm run dev
```

Vite serves `http://localhost:5173` and proxies `/api` to `http://localhost:8080`. Start the backend first, then open the UI and sign in with the demo account. Pages: sign-in, company directory, company overview, quarter research, promises, developments, activity, PDF upload, transcript detail, and promise detail.

```powershell
npm test
npm run build
```

CORS for the Vite origin is enabled by default (`CORS_ALLOWED_ORIGINS`, default `http://localhost:5173`).

---

## API

### Authentication

All APIs except `GET /api/auth/csrf` and `POST /api/auth/login` require a logged-in session. State-changing requests also need CSRF: call `GET /api/auth/csrf`, then send the returned token in the `X-XSRF-TOKEN` header (or rely on the `XSRF-TOKEN` cookie for browser clients).

```bash
# 1) Get a CSRF token (also sets the XSRF-TOKEN cookie)
curl -c cookies.txt -b cookies.txt http://localhost:8080/api/auth/csrf

# 2) Log in (use the token from step 1 as X-XSRF-TOKEN)
curl -c cookies.txt -b cookies.txt -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -H "X-XSRF-TOKEN: <token>" \
  -d '{"username":"demo","password":"demo"}'

# 3) Call protected APIs with the same cookie jar and CSRF header
curl -c cookies.txt -b cookies.txt http://localhost:8080/api/auth/me

# 4) Log out
curl -c cookies.txt -b cookies.txt -X POST http://localhost:8080/api/auth/logout \
  -H "X-XSRF-TOKEN: <token>"
```

| Status | When |
|---|---|
| `200` | Login succeeded (`{"username":"..."}`), or CSRF/me response. |
| `204` | Logout succeeded. |
| `401` | Missing/invalid session, or invalid username/password (same message either way). |
| `403` | Authenticated session but missing/invalid CSRF on a state-changing request. |

Every authenticated user can access the same shared company/transcript/promise catalogue. There are no roles or per-user visibility rules in this phase.

### Submit a transcript

`POST /api/transcripts` stores pasted earnings-call transcript text for one company and fiscal quarter. It does not extract promises; extraction is a separate, later step.

| Field | Rules |
|---|---|
| `companyTicker` | Required. One of `COFORGE`, `KPITTECH`, `LTIM`, `NEWGEN`, `PERSISTENT` (case-insensitive). |
| `fiscalYear` | Required. 2000–2100. |
| `fiscalQuarter` | Required. 1–4. |
| `text` | Required, not blank, at most 500,000 characters. |

```bash
curl -X POST http://localhost:8080/api/transcripts \
  -H 'Content-Type: application/json' \
  -d '{"companyTicker": "KPITTECH", "fiscalYear": 2026, "fiscalQuarter": 1, "text": "We expect revenue growth of 15% next year."}'
```

`201 Created`:

```json
{"id":"028273ed-6149-439c-a2ee-8ff495cbbd43","companyTicker":"KPITTECH","companyName":"KPIT Technologies","fiscalYear":2026,"fiscalQuarter":1,"textLength":42,"createdAt":"2026-10-14T12:28:32.523802Z"}
```

Errors use the RFC 9457 problem-details format (`application/problem+json`):

| Status | When |
|---|---|
| `400` | Missing, blank, out-of-range, or oversized fields (listed in `errors`); malformed JSON or wrong field types; unknown `companyTicker` (the response lists supported tickers). |
| `409` | A transcript already exists for that company, fiscal year, and quarter. |
| `415` | The request body is not `application/json`. |

```json
{"detail":"One or more fields are invalid.","instance":"/api/transcripts","status":400,"title":"Bad Request","errors":[{"field":"fiscalQuarter","message":"must be between 1 and 4"},{"field":"text","message":"is required and must not be blank"}]}
```

### Extract promises from a transcript

`POST /api/transcripts/{id}/extract` sends a stored transcript to the selected provider. The default is Gemini, so set `GEMINI_API_KEY`. It validates the reply and, when the reply is valid, saves promises and statement references. It then runs reconciliation before the HTTP call returns. A reconciliation failure is stored on the run and does not undo the saved extract. The call is synchronous. When the provider is Claude, each attempt waits up to `CLAUDE_TIMEOUT`, and transient failures are retried up to `CLAUDE_MAX_ATTEMPTS`.

```bash
curl -X POST http://localhost:8080/api/transcripts/<transcript id>/extract
```

`200 OK` returns `transcriptId`, `promiseCount`, `promises`, `statementCount`, `statements`, and `usage`. Each promise has `id`, `statement`, `sourceQuote`, `category`, `importance` (`HIGH`/`MEDIUM`/`LOW`), `timeframe` (or omitted), and `status`. A transcript with no promises returns `promiseCount: 0`. `usage` has `provider`, `model`, `attempts`, `inputTokens`, `outputTokens`, `estimatedCostUsd`, and `latencyMillis`. Token fields are omitted from the cost when Claude does not return them. Gemini and the other providers still return `usage`, with token fields empty.

`GET /api/transcripts/{id}/extractions` lists every extract call for that transcript, newest first. Each row adds `id`, `transcriptId`, `attemptCount`, `failureCategory` (or null), `status` (`SUCCESS` or `FAILED`), and `createdAt` to the usage fields. Failed calls are stored too, so cost and the failure category can be inspected after a `4xx` or `5xx`.

The reply must be JSON with `promises` and `statements` lists. Quotes must appear in the transcript, ignoring whitespace and a few punctuation differences, and may skip a repeated PDF page header. If any item fails, nothing from that reply is saved. Field rules and the closed category list are in [Chapter 6 of the handbook](docs/implementation/PROMISE_LEDGER_HANDBOOK.md#ch-06). The prompt is `backend/src/main/resources/prompts/promise-extraction.txt`. The error text still says "Claude returned" for every provider.

Input size is estimated as one token per four characters of the prompt plus the transcript. Above `CLAUDE_MAX_INPUT_TOKENS`, the call is rejected before HTTP. `429` responses wait for `Retry-After` when Claude sends one, capped by `CLAUDE_RETRY_MAX_BACKOFF`. Other retries use exponential backoff with jitter. Client errors such as `400` and `401` are not retried. After `CLAUDE_CIRCUIT_FAILURE_THRESHOLD` consecutive provider failures, further calls fail immediately until `CLAUDE_CIRCUIT_OPEN_DURATION` has passed. The API key is read from the environment and is never written to logs.

| Status | When |
|---|---|
| `400` | The transcript exceeds `CLAUDE_MAX_INPUT_TOKENS`. Nothing is saved. |
| `404` | The transcript does not exist. |
| `409` | Promises have already been extracted for the transcript. |
| `502` | The provider returned an error, or the reply was empty, malformed, or failed validation (listed in `errors`). Nothing from that reply is saved. |
| `503` | The selected provider's API key is not configured. The default provider is Gemini, so set `GEMINI_API_KEY`. For Claude, this is also returned when the circuit is open or the concurrency limit was reached. |
| `504` | The provider did not reply within its timeout (`GEMINI_TIMEOUT` by default, `CLAUDE_TIMEOUT` on the final Claude attempt). Nothing is saved. |
| `500` | The promises could not be saved. Nothing is saved. |

The transcript stays stored after any failure, so extraction can be retried. The provider call itself is retried only for transient failures, and only within the attempt bound.

### Browse companies and promises

Authenticated read APIs for the React UI:

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/companies` | Shared company catalogue |
| `GET` | `/api/companies/{id}` | Company ledger: transcripts/promises grouped by fiscal year and quarter (newest first) |
| `GET` | `/api/promises/{id}` | Promise detail with source quote, timeframe, assessment label, and verification evidence |

`OPEN` promises are labeled `Unassessed`. Missing transcripts or empty quarters are returned as empty groups — never inferred as missed promises. Speaker identity is not in the domain model yet and is returned as `null`.

---

## Documentation

Read [docs/implementation/PROMISE_LEDGER_HANDBOOK.md](docs/implementation/PROMISE_LEDGER_HANDBOOK.md). Files under `docs/` that are not that handbook are supporting notes. Several of them describe planned work. Coding agents should follow [AGENTS.md](AGENTS.md).
