# Authentication and API contract (frontend <-> backend)

## Session flow

1. `GET /api/v1/auth/me` on app start. `200` means signed in; `401` means signed out (not an error).
2. `POST /api/v1/auth/register` or `/login` with JSON. On success the backend creates a fresh server-side
   session (JDBC-backed, `SESSION` cookie: HttpOnly, SameSite=Lax, Secure in production) and returns the user.
3. Every later call sends the cookie (`credentials: "include"`). A `401` on any data call means the session
   expired: the client clears local state and `RequireAuth` redirects to `/login?reason=session_expired`.
4. `POST /api/v1/auth/logout` invalidates the session. Sign-in is throttled: 5 failures per address+email
   per 15 minutes returns `429`.

## CSRF

State-changing requests (`POST`/`PUT`/`PATCH`/`DELETE`) must send the `X-XSRF-TOKEN` header. The client fetches
the token from `GET /api/v1/auth/csrf`, caches it, and if the backend answers `403` with code `CSRF_INVALID`
it fetches a fresh token and retries once. Only the GitHub webhook is exempt (it is HMAC-signed instead).

## Error body (all failures, including 401/403 from the security filter chain)

```json
{
  "error": "VALIDATION_FAILED",
  "message": "Please correct the highlighted fields",
  "path": "/api/v1/auth/register",
  "timestamp": "2026-11-03T05:00:00Z",
  "details": [],
  "fieldErrors": { "email": "Must be a valid email address" }
}
```

`error` is one of `VALIDATION_FAILED, UNAUTHORIZED, FORBIDDEN, CSRF_INVALID, BAD_REQUEST, NOT_FOUND, CONFLICT,
TOO_MANY_REQUESTS, SERVICE_UNAVAILABLE, INTERNAL_ERROR`. The frontend turns this into `ApiClientError`
(`message`, `status`, `code`, `fieldErrors`). Unreachable backend is reported client-side as `NETWORK_ERROR` (status 0).

## Validation rules (enforced on the backend, mirrored in `frontend/src/auth/validation.ts`)

| Field | Rule |
| --- | --- |
| email | required, max 254, must look like `name@domain.tld` |
| password (register) | 8 to 72 characters and at most 72 UTF-8 bytes (bcrypt limit), not blank, not equal to the email |
| password (login) | required, max 128 |
| fullName | required, max 100, no control characters or `<` `>` |
| owner / repo (GitHub) | GitHub naming rules (`[A-Za-z0-9-]{1,39}` / `[A-Za-z0-9._-]{1,100}`) |
| installationId, prNumber | positive integers |
| selectedFiles | 1 to 300 non-blank paths, each at most 1024 characters, all present in the PR diff |

## GitHub App connection

`GET /api/v1/auth/github/connect` returns the install URL with a single-use, 10-minute `state`. GitHub then
redirects the browser to `/api/v1/auth/github/callback`. Because that is a browser navigation, **every** outcome is
a redirect to the frontend: `/github?connected=true` on success, `/github?github_error=<code>` on failure
(`pending_approval, invalid_state, session_expired, access_denied, missing_parameters, not_configured,
unsupported_action, failed`), or `/login?reason=session_expired` if there was no session.

## Local development

Leave `VITE_API_BASE_URL` empty. The Vite dev server proxies `/api` to `localhost:8080`, so cookies and CSRF stay
same-origin. Use `localhost` consistently (not `127.0.0.1` in one place and `localhost` in another).
