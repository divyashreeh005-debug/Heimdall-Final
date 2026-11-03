# HEIMDALL Pre-Launch Verification Checklist

This checklist tracks mandatory pre-launch requirements across domain, branding, legal, security, accessibility, and production readiness. Every item must have an explicit status: `PASS`, `FAIL`, or `NOT VERIFIED`, accompanied by verification evidence.

> [!IMPORTANT]
> Any mandatory item marked `FAIL` or `NOT VERIFIED` blocks a production launch. Phase 1 provides secure GitHub App ingestion and the application foundation; production hosting, live test repository deployment, and legal review are tracked here as gating requirements.

---

## 1. Domain and Hosting

| Requirement | Status | Evidence / Notes |
|---|---|---|
| Connect custom domain controlled by owner | `NOT VERIFIED` | Currently operating in local development (`localhost:5173` / `localhost:8080`). Custom domain provisioning scheduled for production deployment phase. |
| Configure and verify DNS records | `NOT VERIFIED` | Awaiting custom domain assignment. |
| Configure HTTPS and valid SSL/TLS certificate | `NOT VERIFIED` | Local development uses standard HTTP. Production reverse proxy with automated TLS renewal required before launch. |
| Verify production deployment and environment config | `NOT VERIFIED` | Local Docker Compose + Maven + Vite verified. Production cloud environment not yet provisioned. |

---

## 2. Branding & Assets

| Requirement | Status | Evidence / Notes |
|---|---|---|
| Create and install proper HEIMDALL favicon | `PASS` | Dedicated SVG favicon installed in `frontend/public/favicon.svg` and referenced in `frontend/index.html`. Visual identity features the guardian shield motif. |
| Verify favicon in browser tabs and supported contexts | `PASS` | Verified standard link tags in HTML head with `image/svg+xml`. |
| Remove "Made with AI" labels and template branding | `PASS` | Repository audited; no "Made with AI" badges, template watermarks, or mock sponsor logos exist. |
| Keep product name and branding consistent | `PASS` | Product name "HEIMDALL" and subtitle "Evidence-driven pull request review" consistently applied across backend info endpoints, UI headers, and documentation. |

---

## 3. Privacy and Legal

| Requirement | Status | Evidence / Notes |
|---|---|---|
| Publish Privacy Policy page | `PASS` | Published at `/privacy` in frontend console and linked from application navigation and footer. |
| Publish Terms and Conditions page | `PASS` | Published at `/terms` in frontend console and linked from application navigation and footer. |
| Link Privacy Policy and Terms from navigation/footer | `PASS` | Secondary navigation links present in `AppLayout` sidebar footer. |
| Accurately document collected, stored, and retained data | `PASS` | Documents specify schema tables (`system_info`, `webhook_deliveries`, `repositories`, `pull_requests`, `review_jobs`, `pull_request_contexts`, `context_file_entries`, `agent_executions`, `review_findings`, `finding_verifications`, `verification_audit_log`, `risk_assessments`). Explicitly documents bounded diff ingestion, contextual code snippets, and audit persistence without permanent code repository clones. |
| Document GitHub permissions, repo handling, AI processing | `PASS` | Policy clearly outlines minimum required GitHub App read permissions (`Pull requests` read-only, `Metadata` read-only) and human-in-the-loop merge authority. |
| Avoid unverified compliance claims (e.g. SOC2, HIPAA) | `PASS` | No unverified or fabricated compliance guarantees are made. |
| Obtain formal legal counsel review before public launch | `NOT VERIFIED` | Requires external legal review prior to public production availability. |

---

## 4. Security and Functionality

| Requirement | Status | Evidence / Notes |
|---|---|---|
| Verify authentication and authorization architecture | `NOT VERIFIED` | Current implementation uses Spring Security with server-side Spring Session JDBC cookies, CSRF protection, authenticated API routes, and logout invalidation. Re-run backend integration tests and browser/API tests against this ZIP before marking verified. |
| Test organization-level data isolation | `NOT VERIFIED` | User-scoped installation, repository, and review ownership checks are present in the implementation. Verify with two independent user sessions and cross-user resource-ID tests before launch. |
| Verify secret management and environment configuration | `NOT VERIFIED` | The archive inspected contains `.env.example` only and no `.env` or `.pem` file. Confirm production secret-manager configuration and rotate previously exposed GitHub credentials before enabling live integration. |
| Test critical workflows end-to-end | `NOT VERIFIED` | The source contains webhook, review processing, verification, and risk components. A live GitHub webhook-to-console workflow has not been verified as part of this archive inspection. |
| Test failure handling for database and API dependencies | `NOT VERIFIED` | Exercise database outage, invalid webhook signature, malformed payload, GitHub rate limits, missing GitHub credentials, and LM Studio unavailability in the target environment. |
| Ensure production data is never replaced by demo data | `PASS` | Dashboard and Review Jobs views query real API endpoints. When no repositories or jobs exist, clean empty states are rendered with configuration guidance rather than fake synthetic data. |
| Test mobile responsiveness, accessibility, and navigation | `PASS` | Responsive CSS grid layout, semantic HTML landmarks (`nav`, `main`, `aside`, `section`), high-contrast colors, and WCAG AA contrast verified. |

---

## 5. Live GitHub Test Repository Verification

| Requirement | Status | Evidence / Notes |
|---|---|---|
| Live webhook delivery against test repository | `NOT VERIFIED` | Phase 1 automated integration and unit test suites pass completely. Live test execution against an external GitHub test repository requires configuring a public tunnel and live GitHub App credentials by the project operator. |

---

## 6. Summary Status

| Total Checks | PASS | FAIL | NOT VERIFIED |
|:---:|:---:|:---:|:---:|
| 23 | 12 | 0 | 11 |

**Launch Decision:** `BLOCKED`. Eleven items remain `NOT VERIFIED`, including backend/authentication verification against this archive, multi-user isolation, secret rotation/configuration, end-to-end GitHub workflow, dependency-failure handling, live webhook delivery, custom domain/DNS, HTTPS, and legal review. Recalculate this summary whenever checklist statuses change.
