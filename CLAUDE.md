# Claude Coding Rules

- This is an MVP project called PromiseLedger
- Read `docs/implementation/PROMISE_LEDGER_HANDBOOK.md` before describing or changing behaviour. `AGENTS.md` lists the rules that must not be broken
- DO NOT over-engineer
- No microservices, no queue, no worker
- Username/password session authentication only (no OAuth/SSO, no RBAC)
- No payments or subscriptions
- Keep backend simple monolith
- Do not rewrite Flyway V1–V15

MVP constraint:
Only 5 companies

Core goal:
Extract and track management promises over time

Always prioritize simplicity over abstraction
