# Code map

A file index for the handbook. Open these first. The workflow pages explain the path. This page only says what each file is for and what it calls next.

## Startup and secrets

| File | Responsibility | Next |
| --- | --- | --- |
| `backend/src/main/resources/application.properties` | Datasource, provider, session, embeddings, log level | Profile files override it |
| `backend/src/main/resources/application-local.properties` | DEBUG logs and LocalStack endpoint | `AwsSecretStore` |
| `backend/src/main/resources/application-prod.properties` | INFO logs, real Secrets Manager | AWS default credentials |
| `backend/src/main/java/com/promiseledger/secrets/AwsSecretStore.java` | Reads a secret when enabled | Provider client `isConfigured` |
| `docker-compose.yml` | Postgres and LocalStack | Flyway on API startup |
| `backend/src/main/java/com/promiseledger/security/DemoUserInitializer.java` | Inserts the demo user once | `users` |

## Authentication

| File | Responsibility | Next |
| --- | --- | --- |
| `backend/src/main/java/com/promiseledger/security/SecurityConfig.java` | Which routes are public, CSRF, logout | Controllers |
| `backend/src/main/java/com/promiseledger/security/AuthController.java` | CSRF, login, current user | `DatabaseUserDetailsService` |
| `backend/src/main/java/com/promiseledger/security/DatabaseUserDetailsService.java` | Password hash lookup | `users` |
| `frontend/src/auth/AuthContext.tsx` | Login state | `frontend/src/api/client.ts` |
| `frontend/src/App.tsx` | Routes and the signed-in guard | Pages |

## Transcripts and extraction

| File | Responsibility | Next |
| --- | --- | --- |
| `backend/src/main/java/com/promiseledger/transcript/TranscriptController.java` | Submit, PDF, get | `TranscriptService` |
| `backend/src/main/java/com/promiseledger/transcript/TranscriptService.java` | Ticker, period, duplicate quarter | `transcripts` |
| `backend/src/main/java/com/promiseledger/extraction/ExtractionController.java` | `POST .../extract` | `PromiseExtractionService` |
| `backend/src/main/java/com/promiseledger/extraction/PromiseExtractionService.java` | Status, provider call, save, then the four follow-up stages | `SelectingLlmClient`, then reconciliation and assessment services |
| `backend/src/main/java/com/promiseledger/extraction/SelectingLlmClient.java` | Chooses the provider | `ClaudeClient`, `GeminiClient`, `OllamaClient`, or `GrokClient` |
| `backend/src/main/resources/prompts/promise-extraction.txt` | Extraction instructions | Validated against `ExtractionOutput` |
| `frontend/src/components/TranscriptQuarter.tsx` | Extract button when status is `NOT_EXTRACTED` | Extract endpoint |

## Reconciliation and assessments

| File | Responsibility | Next |
| --- | --- | --- |
| `backend/src/main/java/com/promiseledger/reconciliation/ReconciliationService.java` | One promise decision per statement | `HybridCandidateRetriever`, `promises`, `promise_events`, `progress_observations` |
| `backend/src/main/java/com/promiseledger/reconciliation/CandidateRetriever.java` | Retrieval interface | `HybridCandidateRetriever` |
| `backend/src/main/java/com/promiseledger/reconciliation/PromiseEmbeddingStore.java` | Writes `promise_embeddings` when embeddings are on | Gemini embeddings |
| `backend/src/main/java/com/promiseledger/development/DevelopmentReconciliationService.java` | Development create, update, or resolution | `company_developments`, `development_updates` |
| `backend/src/main/java/com/promiseledger/assessment/PromiseAssessmentService.java` | Quarterly promise judgement, or the insufficient-evidence short path | `promise_assessments` |
| `backend/src/main/java/com/promiseledger/assessment/CompanyAssessmentService.java` | Quarterly company summary, or the sparse-evidence short path | `company_assessments`, `company_assessment_inputs` |
| `backend/src/main/resources/prompts/` | `promise-reconciliation.txt`, `development-reconciliation.txt`, `promise-assessment.txt`, `company-assessment.txt` | Classifier JSON |

## Feedback and UI

| File | Responsibility | Next |
| --- | --- | --- |
| `backend/src/main/java/com/promiseledger/feedback/AnalystFeedbackController.java` | Feedback and override HTTP. Takes the username from the principal | `AnalystFeedbackService` |
| `backend/src/main/java/com/promiseledger/company/CompanyHistoryController.java` | Development and quarterly assessment reads | `CompanyHistoryService` |
| `backend/src/main/java/com/promiseledger/promise/PromiseQueryService.java` | Detail payload: lifecycle, events, observations, assessments, quotes | Repositories |
| `frontend/src/pages/CompanyPage.tsx` | Company sections and promise index | History components |
| `frontend/src/pages/PromisePage.tsx` | History, assessment, feedback, overrides | Panels |
| `frontend/src/components/FeedbackPanel.tsx` | Author's own feedback | `POST/GET /api/feedback` |
| `frontend/src/components/OverridePanel.tsx` | Append-only overrides | `POST/GET /api/assessment-overrides` |

## Migrations and the workflow test

| File | Responsibility |
| --- | --- |
| `backend/src/main/resources/db/migration/V6__enable_pgvector.sql` | `CREATE EXTENSION vector` |
| `V7__domain_schema.sql` through `V13__analyst_feedback.sql` | Domain tables. V7 also defines `map_legacy_promises()` |
| `backend/src/test/java/com/promiseledger/TestcontainersConfiguration.java` | Postgres image for tests |
| `backend/src/test/java/com/promiseledger/LedgerWorkflowTests.java` | Two quarters through extract with a stubbed model |

Test class names for each area are listed in [run-test-debug.md](run-test-debug.md).
