# Run, test, and debug

Command notes that go beyond [PROMISE_LEDGER_HANDBOOK.md](PROMISE_LEDGER_HANDBOOK.md) Chapter 18. The 2026-12-02 test counts are in that chapter.

Commands below were checked against `pom.xml`, `application.properties`, `docker-compose.yml`, `frontend/vite.config.ts`, and `frontend/package.json`. Steps that were not executed while writing this guide are marked. Do not put API keys in these commands. The property names are enough. Values stay in the environment or in Secrets Manager.

JDK 21 is what `backend/pom.xml` compiles with (`java.version` 21). The Maven binary is `backend\mvnw.cmd`. `mvn` is not required on `PATH`.

On this workstation the JDK used for the executed test was `C:\Users\sharm\Downloads\openjdk-21+35_windows-x64_bin\jdk-21`. That path is local to the machine. Point `JAVA_HOME` at whatever JDK 21 is installed. If Maven cannot verify TLS certificates to Maven Central, the same test run needed:

```powershell
$env:JAVA_TOOL_OPTIONS = "-Djavax.net.ssl.trustStoreType=Windows-ROOT"
```

That flag is an environment workaround. It is not in the repo.

## IntelliJ

Not verified by opening IntelliJ in this session. The project layout supports this import:

1. File, Open, and choose the repository root, or open `backend/pom.xml` and trust the Maven project.
2. Project Structure, Project SDK: a JDK 21. The module language level follows `java.version` in the pom.
3. The Maven tool window should use the wrapper (`mvnw`) if IntelliJ offers it. Runner settings inherit `JAVA_HOME`.
4. There is no Spring profile required for tests. Testcontainers starts its own database.
5. To run one class, open `backend/src/test/java/com/promiseledger/LedgerWorkflowTests.java` and use the gutter on the class. To run one method, use the gutter on `twoQuartersKeepProvenanceAndDoNotDuplicateOnRetry`.
6. Active profile `local` is only for the running API, via VM options or environment: `spring.profiles.active=local`. Do not set that on the test run. Tests do not need LocalStack.

## Docker and the two processes

Not re-executed while writing this guide. The files say:

```powershell
# repository root
docker compose up -d --wait
```

Postgres listens on `DB_PORT` or 5432. LocalStack listens on 4566. If 5432 is taken, set `DB_PORT` to a free port and use that same value for the API. `docker compose down` stops the containers and leaves the volumes. Removing `promise-ledger_postgres-data` deletes the local database. Do not delete it just to recover a stuck Testcontainers port.

```powershell
# backend
$env:JAVA_HOME = "<jdk-21>"
.\mvnw.cmd spring-boot:run
```

The API listens on 8080. `application.properties` does not set `server.port`. 8080 is Spring Boot's default. Not overridden in this repo.

```powershell
# frontend
npm install
npm run dev
```

Vite listens on 5173 and proxies `/api` to `http://localhost:8080`. Open `http://localhost:5173/login`. The committed local account is the `app.demo-user` username and password, default `demo` / `demo`. Override `DEMO_USERNAME` and `DEMO_PASSWORD` outside that machine.

`spring-boot:run` was not started for this guide. An API was already listening on 8080 from an earlier debug session. It was left running. A process started before the history routes existed will 404 those routes until it is restarted.

## Tests that were executed

From `backend/`, on 2026-11-25:

```powershell
.\mvnw.cmd -Dtest=LedgerWorkflowTests test
```

Result: `Tests run: 2, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`. Flyway applied versions 1 through 13 on `pgvector/pgvector:pg16`. After the tests exited, Surefire logged `Surefire is going to kill self fork JVM. The exit has elapsed 30 seconds after System.exit(0).` Maven still reported success. That line is not a failed test.

No other test class was executed for SCRUM-51. The classes below exist. Their last result is not claimed here.

PowerShell splits an unquoted `-Dtest=A,B` on the comma. Quote it: `.\mvnw.cmd "-Dtest=TranscriptApiTests,PromiseExtractionApiTests" test`.

Full suite, not run for this guide:

```powershell
.\mvnw.cmd test
```

Frontend, not run for this guide:

```powershell
npm test
```

## One test class from PowerShell

| Area | Class |
| --- | --- |
| Two-quarter workflow, duplicates, retry, pgvector extension | `LedgerWorkflowTests` |
| Submit and duplicate quarter | `TranscriptApiTests` |
| Extract, 409, provider failure | `PromiseExtractionApiTests` |
| Provider adapters | `LlmProviderClientTests`, `ClaudeClientTests` |
| Live Claude, skipped unless both env vars are set | `ClaudeLiveExtractionTests` |
| Promise reconciliation and embeddings | `ReconciliationTests` |
| Developments | `DevelopmentReconciliationTests` |
| Promise assessments | `PromiseAssessmentTests` |
| Company assessments | `CompanyAssessmentTests` |
| Feedback and overrides | `AnalystFeedbackApiTests` |
| History reads | `CompanyHistoryApiTests` |
| Company page ledger | `CompanyLedgerApiTests` |
| Login | `AuthApiTests` |
| Secrets | `SecretsTests` |
| Flyway from empty and from version 6 | `PromiseLedgerApplicationTests`, `MigrationTests`, `DomainMigrationTests`, `ExistingDataImportTests` |
| Domain checks | `DomainSchemaTests`, `PersistenceTests` |

Integration tests need Docker. They do not need a live model key. They do not need the compose stack, because Testcontainers starts a second Postgres.

## Breakpoints

| Question | First breakpoint |
| --- | --- |
| Who is signed in | `AuthController` login method, then `DatabaseUserDetailsService` |
| Duplicate quarter | `TranscriptService.submit` |
| Extract status and provider call | `PromiseExtractionService.extract` |
| Which provider | `SelectingLlmClient.complete` |
| Statement saved but reconciliation failed | The four try/catch blocks at the end of `extract` |
| Why a promise was or was not linked | `ReconciliationService` where the decision is applied |
| Why a development stayed open | `DevelopmentReconciliationService` `UPDATE` versus `RESOLUTION` |
| Why the quarter is insufficient evidence | `PromiseAssessmentService` `hasProgressRecord` |
| Why the company summary is the sparse sentence | `CompanyAssessmentService.assessOne` when `records.material()` is false |
| Why feedback is 401 with a session | `AnalystFeedbackController.username` and the service user lookup. Confirm the controller passes the principal, and that the code does not read `SecurityContextHolder.getContext()` |

Set the breakpoint, submit from the UI or from the HTTP client, and step from the controller into the service. Extract does not return until the provider call finishes, so a breakpoint inside `complete` holds the HTTP request.

## Exercise without the UI

Not re-run for this guide. With the API up and a cookie jar:

1. `GET http://localhost:8080/api/auth/csrf`
2. `POST http://localhost:8080/api/auth/login` with the CSRF header and `{"username":"demo","password":"demo"}` when those defaults are unchanged
3. `POST /api/transcripts` for one of the five tickers, a free year and quarter, and a short text
4. `POST /api/transcripts/{id}/extract`

A 403 on step 2 is CSRF. A 401 is the password. A 503 on step 4 is a missing provider key. A 200 with no promise assessments beyond insufficient evidence is normal when the transcript has no progress statement.

## Common failures

| What you see | Where to look |
| --- | --- |
| API will not start, migration error | Flyway log. Do not edit V1–V13 in place. Add a new version |
| `ddl-auto` validate failure | Entity and the latest migration disagree |
| Connection refused to 5432 | `docker compose ps`. Or set `DB_PORT` to the host port you published |
| 401 on every call | Session cookie missing. Login first. Browser calls need `credentials: 'include'`, which `client.ts` sets |
| 403 on POST | CSRF. Call `GET /api/auth/csrf` and send `X-XSRF-TOKEN`. The UI clears its cached token after a 403 |
| 503 on extract | `llm.provider` key is empty and Secrets Manager has no value. Default provider is `gemini` |
| 502 on extract | Provider HTTP error or rejected JSON. Log `stage=validation` or `stage=provider-request`. Transcript is `FAILED` and can be retried |
| 504 on extract | Read timeout. Default 120 seconds. No retry |
| 409 on submit | That company, year, and quarter already exists |
| 409 on extract | Status is already `EXTRACTED` or `PENDING` |
| 200 but no revised promise | Follow-up stage failed. Search logs for `stage=reconciliation status=failed`. The statement is kept. Those lines omit the stack trace |
| Developments route 404 "No static resource" | The running API is older than `CompanyHistoryController`. Restart it |
| CORS error from the UI | UI origin is not `http://localhost:5173` and `CORS_ALLOWED_ORIGINS` was not updated |
| Tests cannot see Docker | Start Docker Desktop and run the same Maven command again |
| LocalStack errors at startup | You used the `local` profile. Secrets are on and the endpoint is `http://localhost:4566`. Start compose, or run without the profile |
| Log noise | Default is INFO. `local` raises extraction and transcript to DEBUG and still hides bodies |

Logs go to the API process stdout. There is no log file path in the properties. Search for `transcriptId=` and `runId=`.

## One-time MySQL import

The running database is Postgres. Old MySQL rows are not copied automatically. The procedure and the scripts `scripts/export-mysql-data.ps1`, `scripts/import-postgres-data.ps1`, and `scripts/verify-postgres-data.ps1` are in the root [README.md](../../README.md). That import was not run while writing this guide. Leave the volume `promise-ledger_mysql-data` on disk until the export has been taken. `scripts/import-postgres-data.Tests.ps1` checks a missing confirmation, a mismatched database, a production-like name, a remote Docker endpoint, a wrong container, and a matching Compose target. It does not import data.
