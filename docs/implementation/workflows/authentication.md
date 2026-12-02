> Detail for the handbook. If this page and the handbook disagree, follow [../PROMISE_LEDGER_HANDBOOK.md](../PROMISE_LEDGER_HANDBOOK.md).

# Authentication and session

## Trigger

The UI loads `/api/auth/me`, or the user submits the login form. Logout is the header button.

## Path

1. `frontend/src/auth/AuthContext.tsx` calls `GET /api/auth/me` on load.
2. A 401 leaves the user signed out. `Protected` in `frontend/src/App.tsx` sends the browser to `/login`.
3. Login calls `POST /api/auth/login` with a JSON username and password. `frontend/src/api/client.ts` first calls `GET /api/auth/csrf` and sends the token in `X-XSRF-TOKEN`.
4. `AuthController` lowercases the username and asks Spring Security to authenticate. `DatabaseUserDetailsService` loads `users` by username.
5. Success sets an HTTP-only `JSESSIONID`. Session fixation changes the session id. The response body is the username.
6. Logout is `POST /api/auth/logout`. The filter invalidates the session and deletes `JSESSIONID` and `XSRF-TOKEN`. The status is 204.

Anonymous callers may only hit `POST /api/auth/login`, `GET /api/auth/csrf`, and `/error`. Every other `/api` route requires a session. There is no role check. Any authenticated user can read every company and write feedback.

CSRF uses a cookie token repository. The cookie is readable by the browser (`httpOnly` false) so the SPA can copy it into the header. `SecurityConfig` uses `XorCsrfTokenRequestAttributeHandler`. A missing or wrong token is 403 with detail "Access is denied." A missing session is 401 with detail "Authentication is required."

The service layer must not call `SecurityContextHolder.getContext()` for the current user. The security filter uses the `SecurityContextHolderStrategy` bean, and a direct static lookup can see an empty context. Controllers that need the user take `@AuthenticationPrincipal UserDetails` and pass the username in. `AnalystFeedbackController` does this.

## Classes

| Class | Role |
| --- | --- |
| `com.promiseledger.security.SecurityConfig` | CSRF, session, authorization, logout |
| `com.promiseledger.security.AuthController` | `/api/auth/csrf`, `/login`, `/me` |
| `DatabaseUserDetailsService` | Loads the password hash |
| `frontend/src/auth/AuthContext.tsx` | Session state in the browser |
| `frontend/src/api/client.ts` | CSRF header and `credentials: 'include'` |

## Data

Reads `users`. Login does not write a session row. The session is in memory in the Spring process (`SessionCreationPolicy.IF_REQUIRED`). Restarting the API drops sessions. Cookie max age follows `server.servlet.session.timeout` (default 30 minutes). `SESSION_COOKIE_SECURE` defaults to false so local HTTP works.

## Success and failure

| Result | Status | Meaning |
| --- | --- | --- |
| Login accepted | 200 | Body has the username. Cookie is set |
| Bad password or unknown user | 401 | Authentication is required |
| Mutating request without CSRF | 403 | Access is denied |
| Logout | 204 | Cookies cleared |

The local default user is the username and password in `app.demo-user.*`, which are `demo` and `demo` unless `DEMO_USERNAME` and `DEMO_PASSWORD` are set. Change those outside a local machine. The password is stored as a hash.

## Verify

Sign in through the UI at `http://localhost:5173/login`, or send the two HTTP calls above with a cookie jar. `AuthApiTests` covers the API. It was not re-run for this guide.

## Not implemented

OAuth, SSO, remember-me, refresh tokens, and role-based access. A second user can be inserted in `users`, but the UI has no registration screen.
