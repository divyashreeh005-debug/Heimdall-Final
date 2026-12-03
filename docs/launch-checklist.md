


# HEIMDALL Launch Checklist

Every item is `PASS`, `FAIL`, or `NOT VERIFIED`. `NOT VERIFIED` blocks launch.
Last updated: 2026-11-21

## Build & Tests

| # | Item | Status | Evidence | Date |
|---|------|--------|----------|------|
| B1 | Backend `mvn clean test` | PASS | 173 tests, 0 failures, 0 errors, 6 skipped (see B2), BUILD SUCCESS | 2026-11-21 |
| B2 | Enumerate 6 skipped backend tests | NOT VERIFIED | Not yet enumerated; reasons unknown | 2026-11-21 |
| B3 | Backend boots + connects to PostgreSQL + Flyway validates | PASS | Log: Spring Boot 3.4.5, Hikari connected, Flyway "Successfully validated 15 migrations", Tomcat :8080 | 2026-11-21 |
| B4 | Frontend `npm test` | PASS | Vitest: 8 files, 39 tests passed | 2026-11-21 |
| B5 | Frontend `tsc -b && vite build` | PASS | 2063 modules, built in 3.86s | 2026-11-21 |

## Health & readiness

| # | Item | Status | Evidence | Date |
|---|------|--------|----------|------|
| H1 | `/actuator/health` returns UP | PASS | `{"status":"UP","groups":["liveness","readiness"]}` | 2026-11-21 |
| H2 | `/api/v1/system/health` honest about DOWN deps | PASS | Shows `github: DOWN`, `lm-studio: DOWN` with detail strings | 2026-11-21 |
| H3 | `/api/v1/system/ready` returns UP with DB check | PASS | `{"status":"UP","checks":[{"name":"database","status":"UP"}]}` | 2026-11-21 |
| H4 | System detail endpoint gated or summary-only in production | NOT VERIFIED | `/api/v1/system/**` currently permitted unauthenticated | 2026-11-21 |

## Authentication & authorization

| # | Item | Status | Evidence | Date |
|---|------|--------|----------|------|
| A1 | Unauthenticated `/api/v1/auth/me` → 401 | PASS | `{"error":"UNAUTHORIZED",...}`, status 401 | 2026-11-21 |
| A2 | Two-user IDOR: B accesses A's `/jobs/{id}/review` → 404 | NOT VERIFIED | Not yet run | — |
| A3 | Two-user IDOR: B accesses A's `/jobs` list → only B's visible | NOT VERIFIED | Not yet run | — |
| A4 | Two-user IDOR: B accesses A's `/repositories` → only B's visible | NOT VERIFIED | Not yet run | — |
| A5 | Logout invalidates server-side session | NOT VERIFIED | Not yet run | — |
| A6 | CSRF double-submit in real browser (XSRF-TOKEN cookie → X-XSRF-TOKEN header) | NOT VERIFIED | Only unit-tested; not observed in browser network tab | — |

## Webhooks

| # | Item | Status | Evidence | Date |
|---|------|--------|----------|------|
| W1 | Bad signature → 401 | PASS | `{"error":"UNAUTHORIZED","message":"Invalid or missing X-Hub-Signature-256 signature"}` | 2026-11-21 |
| W2 | Missing signature → 401 | NOT VERIFIED | Not yet sent | — |
| W3 | Valid signature, `ping` event → 200, delivery recorded | NOT VERIFIED | Requires real webhook secret | — |
| W4 | Valid signature, `pull_request.opened` → job queued (202) | NOT VERIFIED | Requires real GitHub webhook | — |
| W5 | Duplicate `X-GitHub-Delivery` → idempotent (returns existing) | NOT VERIFIED | Not yet tested | — |

## GitHub App integration

| # | Item | Status | Evidence | Date |
|---|------|--------|----------|------|
| G1 | Rotate previously exposed private key and webhook secret | NOT VERIFIED | Owner action required | — |
| G2 | `/api/v1/github/installations` returns real installations | NOT VERIFIED | `github: DOWN` in health; not configured | — |
| G3 | OAuth install flow completes and associates installation to user | NOT VERIFIED | Not run | — |
| G4 | `getPullRequestFiles` returns real PR files | NOT VERIFIED | Not run | — |
| G5 | `getFileContentAtCommit` returns file source at SHA | NOT VERIFIED | Not run | — |

## AI / LM Studio

| # | Item | Status | Evidence | Date |
|---|------|--------|----------|------|
| L1 | LM Studio reachable at configured base URL | NOT VERIFIED | `lm-studio: DOWN` in health | — |
| L2 | `OpenAiCompatibleClient.chatCompletion` returns parseable JSON from a real model | NOT VERIFIED | Not run against live model | — |
| L3 | `BugDetectionAgent` produces schema-conforming findings against a real PR | NOT VERIFIED | Not run end-to-end | — |
| L4 | `SecurityReviewAgent` produces schema-conforming findings | NOT VERIFIED | Not run end-to-end | — |

## End-to-end pipeline

| # | Item | Status | Evidence | Date |
|---|------|--------|----------|------|
| E1 | Webhook → job created → context assembled → agents run → findings verified → risk assessed → job COMPLETED | NOT VERIFIED | Requires G2–G5 and L1–L4 | — |
| E2 | Verification Guard distinguishes VERIFIED / UNVERIFIED / REJECTED on real findings | NOT VERIFIED | Unit-tested; not observed end-to-end | — |
| E3 | Risk Engine produces MERGE / REVIEW / BLOCK against real inputs | NOT VERIFIED | Unit-tested; not observed end-to-end | — |
| E4 | Frontend renders real review result from live API | NOT VERIFIED | Vitest mocks `fetch` | — |

## Legal & brand

| # | Item | Status | Evidence | Date |
|---|------|--------|----------|------|
| P1 | Privacy Policy page exists and is honest about scope | PASS | `PrivacyPage.tsx` marked "Draft for pre-release review" | 2026-11-21 |
| P2 | Terms page exists and states recommendations are advisory | PASS | `TermsPage.tsx` states "Review recommendations are advisory" | 2026-11-21 |
| P3 | Both pages linked from navigation and footer | PASS | `AppLayout.tsx` Governance section + `AuthPage.tsx` footer | 2026-11-21 |
| P4 | Legal review by qualified counsel | NOT VERIFIED | Operator action required | — |
| P5 | Favicon renders in browser tab | NOT VERIFIED | Not yet visually confirmed | — |
| P6 | No "Made with AI" badges or template branding | PASS | Grep: none found in source | 2026-11-21 |

## Hosting & domain

| # | Item | Status | Evidence | Date |
|---|------|--------|----------|------|
| D1 | Custom domain connected | NOT VERIFIED | Local only | — |
| D2 | HTTPS with valid certificate | NOT VERIFIED | HTTP only locally | — |
| D3 | Production `SESSION_COOKIE_SECURE=true` | NOT VERIFIED | Dev cookie is `HttpOnly; SameSite=Lax`, not `Secure` — expected for localhost | — |
| D4 | Production `CORS_ALLOWED_ORIGINS` set to deployed frontend | NOT VERIFIED | Dev defaults to `http://localhost:5173` | — |
| D5 | `HEIMDALL_SECURITY_DEV_MODE=false` in production | NOT VERIFIED | Confirmed `isDevMode()` returns `false` in code; env not yet audited | — |