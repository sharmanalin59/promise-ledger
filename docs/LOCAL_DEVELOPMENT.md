# Local development

Extra setup notes. The overview is [implementation/PROMISE_LEDGER_HANDBOOK.md](implementation/PROMISE_LEDGER_HANDBOOK.md) Chapter 18, and the short setup is the root [README.md](../README.md).

Step-by-step commands for this repository. Paths are from the repository root unless a block says otherwise. There is no Dockerfile. Dependencies come from `docker-compose.yml`.

A line marked **Executed** was run on this machine on 2026-11-25. A line marked **From config** is taken from the repository and was not run while writing this page. Do not treat an unrun command as a verified startup.

## 1. Prerequisites

| Tool | What the repo requires | Check |
| --- | --- | --- |
| JDK | `backend/pom.xml` sets `java.version` to 21. `JAVA_HOME` must point at a JDK 21. | `java -version` |
| Maven | Not required on `PATH`. Use `backend\mvnw.cmd`. | `.\mvnw.cmd -version` from `backend\` |
| Node.js | The root README says Node 20 or newer. `frontend/package.json` has no `engines` field and there is no `.nvmrc`. | `node -v` and `npm -v` |
| Docker | Docker Desktop with Compose v2. The command is `docker compose`, not `docker-compose`. | `docker version` and `docker compose version` |

**Executed.** `java -version` printed `openjdk version "21"`. `node -v` printed `v22.17.1`. `npm -v` printed `10.9.2`. `docker version` printed server `26.0.0`. `docker compose version` printed `v2.26.1-desktop.1`.

On this machine, Maven downloads needed:

```powershell
$env:JAVA_HOME = "<path-to-jdk-21>"
$env:JAVA_TOOL_OPTIONS = "-Djavax.net.ssl.trustStoreType=Windows-ROOT"
```

`JAVA_TOOL_OPTIONS` is a Windows certificate workaround. It is not part of the project. Use it only when Maven fails with `PKIX path building failed`.

No profile is required to boot. Secrets Manager stays off unless you opt in. Provider keys are environment variables. Use placeholders. Do not commit them.

| Variable | When |
| --- | --- |
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` | Only if Postgres is not on `localhost:5432` with the compose defaults |
| `GEMINI_API_KEY` | Default provider is `gemini`. Required for extraction and embeddings. Not required to sign in or open a company |
| `LLM_PROVIDER` | Optional. `gemini` (default), `claude`, `ollama`, or `grok` |
| `ANTHROPIC_API_KEY`, `XAI_API_KEY` | Only for `claude` or `grok` |
| `EMBEDDINGS_ENABLED` | Optional. `false` keeps structured promise search and skips Gemini embeddings |
| `DEMO_USERNAME`, `DEMO_PASSWORD` | Optional. Local defaults are in `backend/src/main/resources/application.properties` (`app.demo-user.*`). The README table lists those defaults |

The `local` profile turns Secrets Manager on and points it at LocalStack. Do not use it until `scripts/provision-localstack-secrets.ps1` has run. See the root README section "Local secrets". Dummy LocalStack credentials in that section are not AWS keys.

## 2. Backend dependencies

Compose file: `docker-compose.yml` in the repository root. It starts:

| Service | Container | Port |
| --- | --- | --- |
| `postgres` | `promise-ledger-postgres` | `5432` (`DB_PORT` overrides the host port). Image `pgvector/pgvector:pg16` |
| `localstack` | `promise-ledger-localstack` | `4566`. Secrets Manager only |

**From config.** Start and stop from the repository root:

```powershell
Set-Location <repository-root>
docker compose -f docker-compose.yml up -d --wait
docker compose -f docker-compose.yml ps
docker compose -f docker-compose.yml down
```

`down` stops the containers and keeps the volumes. It does not delete database data.

**Executed.** `docker compose -f docker-compose.yml ps` showed both containers `Up` and `healthy`, Postgres on `0.0.0.0:5432` and LocalStack on `0.0.0.0:4566`. `up` and `down` were not run. The stack was already up.

## 3. Spring Boot backend

Folder: `backend`. No Spring profile for the normal run. `application.properties` does not set `server.port`, so the process uses port **8080**. The root README states the same URL.

**From config.** Leave this terminal open.

```powershell
Set-Location <repository-root>\backend
.\mvnw.cmd spring-boot:run
```

Success in that terminal is a log line `Started PromiseLedgerApplication` and a Tomcat port of 8080. Then this public call should return JSON rather than a connection error:

```powershell
Invoke-RestMethod http://localhost:8080/api/auth/csrf
```

Stop with Ctrl+C in that terminal.

`spring-boot:run` was **not executed** for this page, so the live URL was not confirmed by starting a new process. An API may already be bound to 8080. Do not start a second one.

Optional LocalStack profile, from `backend`, after the provision script in the root README:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

## 4. React frontend

Folder: `frontend`. Scripts in `frontend/package.json`: `dev` is `vite`, `build` is `tsc -b && vite build`, `lint` is `eslint .`, `test` is `vitest run`.

**From config.** Leave this terminal open. Start it only after the API is listening.

```powershell
Set-Location <repository-root>\frontend
npm install
npm run dev
```

Vite is configured to listen on **5173** and proxy `/api` to `http://localhost:8080` (`frontend/vite.config.ts`). Open `http://localhost:5173/login`. Stop with Ctrl+C.

`npm install` and `npm run dev` were **not executed** for this page. `node_modules` was already present, which is why the build below could start.

## 5. Build and verification

From `backend`:

```powershell
.\mvnw.cmd -DskipTests package
.\mvnw.cmd test
.\mvnw.cmd -Dtest=LedgerWorkflowTests test
```

**Executed.** `.\mvnw.cmd -DskipTests package` ended with `BUILD SUCCESS` and wrote `backend\target\promise-ledger-0.0.1-SNAPSHOT.jar`. Surefire printed `Tests are skipped.` Maven still warned that two extra repositories returned HTTP 401 for metadata. Those warnings did not fail the build.

**Not executed for this page.** `.\mvnw.cmd test`. In PowerShell, quote a comma-separated list: `.\mvnw.cmd "-Dtest=TranscriptApiTests,PromiseExtractionApiTests" test`. Docker must be running. Tests start their own Postgres and do not need a live model key. Success is `BUILD SUCCESS` and `Failures: 0`.

From `frontend`:

```powershell
npm test
npm run lint
npm run build
```

**Executed.**

- `npm test`: `Test Files 5 passed`, `Tests 7 passed`.
- `npm run lint`: exit code 0, with one warning in `src/auth/AuthContext.tsx` (`react-refresh/only-export-components`). Not a clean warning-free run.
- `npm run build`: **failed.** `tsc -b` stopped on `src/components/FeedbackPanel.tsx` lines 84 and 113: `Property 'replaceAll' does not exist on type 'string'` (and on the feedback-type union). The message says the TypeScript `lib` target may need to be `es2021` or later. `vite build` did not run. This page does not change that file.

## 6. Full startup sequence

Use three terminals. Steps 1 and 4 were observed. Steps 2, 3, and 5 were not started by this page.

1. Repository root: `docker compose -f docker-compose.yml up -d --wait`, then `docker compose -f docker-compose.yml ps`. Both services should be healthy.
2. Terminal A, `backend`: `.\mvnw.cmd spring-boot:run`. Wait until `Started PromiseLedgerApplication`.
3. Terminal B, `frontend`: `npm install` the first time, then `npm run dev`.
4. Browser: `http://localhost:5173/login`. Sign in with the local demo user from `app.demo-user.username` and `app.demo-user.password`. Open a company. That basic path does not call the language model.
5. Extraction needs `GEMINI_API_KEY` (or the `local` profile and a provisioned secret). Without a key, extract returns 503. Signing in still works.

## 7. Troubleshooting

| Symptom | Check |
| --- | --- |
| `docker` or `compose` is not recognized, or the engine is not running | Start Docker Desktop. `docker version` must print a Server section |
| Port 5432 is taken | `$env:DB_PORT = "5433"` before `docker compose up` and before `spring-boot:run` |
| Port 8080 or 5173 is taken | Another API or Vite is running. Stop that process with Ctrl+C, or do not start a second copy |
| Flyway or `validate` error on boot | Read the startup log. Do not edit migrations V1–V14. The compose database must be Postgres 16 with pgvector, not an old MySQL container |
| Connection refused to Postgres | `docker compose -f docker-compose.yml ps`. The postgres row should be healthy |
| `local` profile fails at startup | Secrets are on and LocalStack must be up. A missing secret is not replaced by an environment variable. Use a plain `spring-boot:run` if you only have `GEMINI_API_KEY` |
| JDK mismatch | `java -version` must be 21. `JAVA_HOME` must be that JDK. The wrapper uses `JAVA_HOME` |
| `PKIX path building failed` | Set `JAVA_TOOL_OPTIONS` as in the prerequisites. Do not put that flag in the repo |
| `npm install` or `tsc` errors | Run from `frontend`. Node 20 or newer. The current `npm run build` failure is the `replaceAll` error in `FeedbackPanel.tsx` above |
| UI calls fail, or the browser shows a CORS error | API must be on 8080. The Vite proxy only applies on port 5173. `CORS_ALLOWED_ORIGINS` defaults to `http://localhost:5173` |
| 401 in the UI | Sign in again. The session cookie is `JSESSIONID` |
| 403 on a save | CSRF. Reload and retry. The client sends `X-XSRF-TOKEN` |
| 503 on extract | The selected provider key is missing. Default provider is Gemini |

More failure notes for extraction, reconciliation, and logs are in [implementation/run-test-debug.md](implementation/run-test-debug.md).

## 8. Tracing one transcript

There is no queue. Extraction, both reconciliation passes, and assessment run in the extract request. A later transcript that has not been extracted has no statement references until extract succeeds; the next reconciliation then links it.

Stdout lines use `key=value`. Search PowerShell output for one transcript:

```powershell
Select-String -Pattern "transcriptId=<uuid>"
Select-String -Pattern "reconciliationRunId=<uuid>"
```

A run summary includes `companyId`, `fiscalYear`, `fiscalQuarter`, `extractionRunId`, `reconciliationRunId`, `status`, `durationMs`, and the counts. Per-candidate detail is DEBUG. An item failure logs the exception. The lines do not include the transcript, the prompt, or a credential.

After extract, `GET /api/transcripts/{id}/reconciliation-runs` lists the durable run. `POST /api/transcripts/{id}/reconcile` retries a transcript that is already `EXTRACTED`. A transcript that is not extracted returns 409.
