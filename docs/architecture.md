# HEIMDALL Architecture (Phase 2: Repository Context & Agent Engine)

HEIMDALL is an Agentic AI-assisted GitHub pull request review system. The foundational product principle is **AI can suggest; evidence verifies**.

- **Phase 0**: Monorepo foundation, Spring Boot 3 API, React console, PostgreSQL 16, Flyway migrations, Docker Compose.
- **Phase 1**: Secure GitHub App integration, timing-safe HMAC-SHA256 webhook ingestion, idempotent deduplication, asynchronous diff retrieval.
- **Phase 2 Milestone 2.1**: Repository Context Engine — bounded GitHub repository file fetching, binary/sensitive exclusion, diff hunk range parsing, token/byte budgeting.
- **Phase 2 Milestone 2.2**: Agent Architecture Foundation — immutable domain contracts, concurrent `AgentOrchestrator`, bounded thread pool, failure isolation, timeout protection, late-completion guard, Flyway V4 schema.

---

## 1. System Topology

```
                  ┌──────────────────────────────────────────────┐
                  │                 GitHub App                   │
                  │   - Least-privilege PR Read-only             │
                  │   - Webhook events (pull_request)            │
                  └──────────────┬───────────────────────────────┘
                                 │ Webhook (HMAC-SHA256)
                                 ▼
┌────────────────────────────────────────────────────────────────────────┐
│                          HEIMDALL Backend                              │
│                                                                        │
│  [ WebhookController ] ──▶ [ WebhookSignatureVerifier ]                │
│            │                                                           │
│            ▼                                                           │
│  [ ReviewJobService ] ──▶ Idempotency check & Upsert repo/PR           │
│            │                                                           │
│            ▼ (Async)                                                   │
│  [ ReviewJobProcessor ]                                                │
│            │                                                           │
│            ├──▶ [ GitHubApiClient ] ──▶ Fetch PR diff                  │
│            │                                                           │
│            ├──▶ [ RepositoryContextEngine ] ──▶ Bounded Context        │
│            │       ├── Diff hunk parsing & line window slicing         │
│            │       └── Binary & sensitive file exclusions              │
│            │                                                           │
│            └──▶ [ AgentOrchestrator ] ──▶ Concurrent Agent Pipeline    │
│                    ├── [ BugDetectionAgent ] ──▶ [ OpenAiCompatibleClient ] (LM Studio)
│                    ├── [ SecurityReviewAgent ] ──▶ [ OpenAiCompatibleClient ] (LM Studio)
│                    ├── Grounding validation & verbatim evidence checks │
│                    ├── Bounded ThreadPoolTaskExecutor                  │
│                    ├── CompletableFuture concurrency & timeout budget  │
│                    ├── Fault isolation & late-completion suppression   │
│                    └── Transactional AgentPersistenceService           │
│                                                                        │
│  [ PostgreSQL 16 ] (Flyway Schema v4)                                  │
│     - webhook_deliveries                                               │
│     - repositories, pull_requests, review_jobs                         │
│     - pull_request_contexts, context_file_entries                      │
│     - agent_executions, review_findings                                │
└────────────────────────────────────────────────────────────────────────┘
                                 ▲
                                 │ REST APIs (/api/v1/jobs, /context, /executions, /findings)
┌────────────────────────────────┴───────────────────────────────────────┐
│                          HEIMDALL Console                              │
│  - System Health (Live checks)                                         │
│  - Review Jobs & Connected Repositories                                │
│  - Governance (Privacy Policy, Terms of Service)                       │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Agent Domain Contracts & Lifecycle

### Domain Contracts
- **`ReviewAgent`**: Independent, testable review component exposing `getAgentId()`, `getAgentType()`, and non-blocking `CompletableFuture<AgentResult> execute(AgentInput input)`. Agents have no direct access to persistence or orchestration lifecycles.
- **`AgentInput`**: Immutable record with defensive copies of `contextFiles`, review job identifiers, commit SHAs (`baseSha`, `headSha`), trigger event, and explicit byte/line/timeout budgets. Contains no GitHub credentials or secrets.
- **`AgentResult`**: Structured outcome with execution status (`SUCCESS`, `FAILED`, `TIMED_OUT`, `CANCELLED`), duration, sanitized error messages (redacting authorization tokens), and validated findings.
- **`ReviewFinding`**: Strongly validated finding model:
  - `filePath`: Relative repository path; strictly rejects absolute paths (`/`, `C:`) and directory traversals (`..`).
  - `startLine` / `endLine`: Validated ranges (`startLine > 0`, `endLine >= startLine`).
  - `confidence`: Bounded in `[0.00, 1.00]`.
  - Non-blank `title`, `description`, `evidenceSnippet`, `reasoningSummary`, `suggestedRemediation`.
  - `verificationStatus`: Explicitly initialised to `UNVERIFIED`.
- **Enums**: `AgentType` (`BUG`, `SECURITY`, `TEST_ADEQUACY`, `IMPACT`, `CUSTOM`), `AgentExecutionStatus`, `FindingSeverity`, `VerificationStatus`.

### Execution Lifecycle
```
[QUEUED / INITIALIZED] ──▶ [IN_PROGRESS] ──┬──▶ [SUCCESS] (Validated findings persisted)
                                          ├──▶ [FAILED]  (Isolated exception / saturation)
                                          ├──▶ [TIMED_OUT] (Exceeded timeout budget)
                                          └──▶ [CANCELLED]
```

---

## 3. Concurrency, Timeout, and Fault Isolation

1. **Dedicated Bounded Thread Pool**:
   - Uses Spring's `ThreadPoolTaskExecutor` with managed prefix `heimdall-agent-`.
   - Core pool, max pool, and queue capacity are explicitly configured via `heimdall.agent.*`.
   - Thread pool saturation throws `RejectedExecutionException`, caught cleanly by the orchestrator and recorded as `FAILED ("Executor saturated")` without impacting other running tasks.
2. **Timeout Policy**:
   - Enforced per agent via `CompletableFuture.orTimeout(...)`.
   - Handled via `AtomicBoolean completedOrTimedOut` in-memory compare-and-set.
3. **Late-Completion Suppression**:
   - If an agent completes after the timeout has fired, the `compareAndSet(false, true)` returns `false`.
   - Database updates execute an atomic conditional query:
     `UPDATE agent_executions SET status = :status WHERE id = :id AND status = 'IN_PROGRESS'`
   - A late completion cannot overwrite `TIMED_OUT` or `FAILED` states.
4. **Failure Isolation**:
   - If one agent fails or times out, sibling agents continue running unimpeded.
   - Successful findings from healthy agents are safely committed using `Propagation.REQUIRES_NEW`.

---

## 4. Database Schema (Flyway V1 - V6)

- `system_info`: Schema version metadata (`schema.phase = '3'`).
- `webhook_deliveries`: Webhook delivery headers, timestamps, and payload logs.
- `repositories` & `pull_requests`: Repository and PR tracking.
- `review_jobs`: Review lifecycle, attempt counts, diff size, truncation flag.
- `pull_request_contexts`: Bounded PR context tracking, byte and line totals, truncation flag.
- `context_file_entries`: Per-file source snippets, hunk line ranges, and exclusion statuses (`EXCLUDED_BINARY`, `EXCLUDED_SENSITIVE`, etc.).
- `agent_executions`: Unique per `(job_id, agent_id)`, recording status, duration, error message, and findings count.
- `review_findings`: Validated findings linked to execution and job, with check constraints on confidence `[0.00, 1.00]`, line numbers, and foreign keys with `ON DELETE CASCADE`.
- `finding_verifications`: Dedicated 1:1 table per finding storing verified status, verification method, reason, evidence references, commit SHA, verifier version, changed line overlap, and timestamp.
- `verification_audit_log`: Immutable append-only audit trail logging transitions (`INITIAL_VERIFICATION`, `STATUS_TRANSITION`, `VERIFICATION_UPDATE`) with previous status, new status, method, reason, commit SHA, and timestamp.
- `risk_assessments`: Deterministic risk assessment records storing decision (`MERGE`, `REVIEW`, `BLOCK`), risk level (`LOW`, `MEDIUM`, `HIGH`, `CRITICAL`), risk score `[0, 100]`, decision reasons, contributing finding IDs, applied rules, commit SHA, engine version (`1.0.0`), and `is_current` active flag.

---

## 5. Configuration Reference

```yaml
heimdall:
  context:
    max-files: ${CONTEXT_MAX_FILES:30}
    max-file-size-bytes: ${CONTEXT_MAX_FILE_SIZE_BYTES:262144} # 256 KB
    max-total-context-bytes: ${CONTEXT_MAX_TOTAL_CONTEXT_BYTES:1048576} # 1 MB
    max-retrieved-lines: ${CONTEXT_MAX_RETRIEVED_LINES:3000}
    surrounding-context-lines: ${CONTEXT_SURROUNDING_CONTEXT_LINES:25}
  agent:
    enabled: ${AGENT_ENGINE_ENABLED:true}
    timeout-seconds: ${AGENT_TIMEOUT_SECONDS:30}
    core-pool-size: ${AGENT_CORE_POOL_SIZE:2}
    max-pool-size: ${AGENT_MAX_POOL_SIZE:8}
    queue-capacity: ${AGENT_QUEUE_CAPACITY:50}
```

---

## 6. Review Results API & Console Display (Phase 2 Milestone 2.5)

- **Consolidated Review API**:
  - `GET /api/v1/jobs/{jobId}/review`: Unified payload combining job metadata, PR details, context retrieval summary, agent execution metrics, grounded findings, and distinct affected files list.
  - `GET /api/v1/jobs/{jobId}/findings`: Granular findings with query parameter filtering by severity (`CRITICAL`, `HIGH`, `MEDIUM`, `LOW`) and agent type (`BUG`, `SECURITY`).
  - `GET /api/v1/jobs/{jobId}/executions`: Execution records per agent detailing duration, status, and sanitized error messages.
- **Frontend Review Console**:
  - Route: `/jobs/:jobId` and `/reviews/:jobId`.
  - Review Overview: repo name, PR title, author, commit SHAs (`headSha`, `baseSha`), and review status.
  - Agent Executions: Dedicated status cards for `BugDetectionAgent` and `SecurityReviewAgent`.
  - Partial Failure Handling: Displays clear warning banner identifying failed agent without obscuring findings from successful agents.
  - Candidate Findings: Displays grounded code evidence, reasoning summary, suggested remediation, confidence score, and `UNVERIFIED` state.
  - Filtering: Multi-dimensional interactive filters by severity, agent, and affected file path.
  - Honest States: Clear loading, 404 not found, backend connection error with retry, and empty review states.

---

## 7. Evidence Verification Guard (Phase 3 Milestone 3.1)

- **Core Principle**: "AI can suggest. Evidence verifies."
- **Independent Verification Subsystem**:
  - `VerificationGuard`: Independent service decoupled from LLM inference engines.
  - Verification checks:
    1. Finding completeness and schema validation (`REJECTED_SCHEMA_INVALID`).
    2. Commit SHA consistency (`REJECTED_STALE_COMMIT_SHA`).
    3. Review job and repository association (`REJECTED_JOB_MISMATCH`).
    4. File path normalization and path traversal protection (`REJECTED_PATH_TRAVERSAL`).
    5. File existence validation in context (`REJECTED_FILE_NOT_FOUND`).
    6. Context truncation and exclusion detection (`INSUFFICIENT_CONTEXT_OR_TRUNCATED`, `EXCLUDED_FILE_CONTEXT`).
    7. Line-range validation against retrieved context bounds (`REJECTED_LINE_OUT_OF_BOUNDS`).
    8. Verbatim and normalized evidence excerpt matching (`REJECTED_EVIDENCE_MISMATCH`).
    9. Changed-line relevance checking (`changedLineOverlap`).
    10. Deterministic defect confirmation (`DETERMINISTIC_SYNTACTIC_CONFIRMATION`, `DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION`).
- **Honest Verification States**:
  - `VERIFIED`: Evidence matched, lines validated, and defect independently confirmed via deterministic syntactic/security rules.
  - `UNVERIFIED`: Code matched and location validated, but defect cannot be proven deterministically, or context was truncated/excluded. Retained as unverified candidate requiring human review.
  - `REJECTED`: Path traversal, missing file, out-of-bounds lines, stale commit SHA, or fabricated evidence mismatch.

---

## 8. Verification Persistence and Audit Trail (Phase 3 Milestone 3.2)

- **Dedicated Persistence Layer**:
  - `FindingVerificationEntity`: Stores current verification state per finding, uniquely mapped via `finding_id`. Contains verification method, verifier version (`1.0.0`), commit SHA, changed line overlap, and justification reason.
  - `VerificationAuditLogEntity`: Immutable append-only audit trail capturing every verification decision, initial evaluation (`INITIAL_VERIFICATION`), and status transition (`STATUS_TRANSITION`).
- **Idempotency & Stale Guard**:
  - Verification execution compares current status, method, reason, and commit SHA against existing records. Identical re-verifications do not produce redundant audit log entries.
  - Verification fails fast with `IllegalStateException` if the context `headSha` does not match the active review job's `headSha`.
- **Granular Verification Endpoints**:
  - `GET /api/v1/jobs/{jobId}/verifications`: Retrieves all finding verifications for the job.
  - `GET /api/v1/jobs/{jobId}/findings/{findingId}/verification`: Retrieves verification details for a finding, enforcing job boundary authorization.
  - `GET /api/v1/jobs/{jobId}/findings/{findingId}/audit-log`: Retrieves complete chronological audit trail for a finding.
  - `POST /api/v1/jobs/{jobId}/verify`: Re-triggers verification and persistence across all findings for a review job.

---

---

## 9. Deterministic Risk Engine (Phase 3 Milestone 3.3)

- **Zero-LLM Decision Authority**: The final pull request risk decision is computed strictly by `DefaultDeterministicRiskEngine` using deterministic domain rules and verified evidence. Models only suggest findings; they never decide mergeability.
- **Fail-Closed Principle**: If context is missing/truncated, agents fail/timeout, findings are unverified, or commit SHAs mismatch, the engine fails closed to `REVIEW` or `BLOCK`. It never defaults to `MERGE`.
- **Decision Outcomes**:
  - `BLOCK`: Triggered by verified critical defects (`RULE_BLOCK_VERIFIED_CRITICAL`), verified high-severity security vulnerabilities (`RULE_BLOCK_VERIFIED_SECURITY`), or stale commit head SHAs (`RULE_BLOCK_STALE_COMMIT`).
  - `REVIEW`: Triggered by unverified high/medium candidate findings requiring human judgment (`RULE_REVIEW_UNVERIFIED_HIGH_RISK`, `RULE_REVIEW_UNVERIFIED_MEDIUM_RISK`), verified medium defects (`RULE_REVIEW_VERIFIED_DEFECT`), context budget truncation (`RULE_REVIEW_CONTEXT_TRUNCATED`), or agent failure/timeout (`RULE_REVIEW_AGENT_INCOMPLETE`).
  - `MERGE`: Permitted only when all required agents succeed, context is complete, no blocking or review-required findings exist, and the review matches the current PR head SHA (`RULE_MERGE_CLEAN_VERIFIED`). Honest semantics: indicates HEIMDALL found no configured reason to block or request review; not a guarantee of bug-free code.
- **Deterministic Score Formula & Risk Level**:
  - Raw score bounded in `[0, 100]`.
  - Stale commit: +100 | Verified Critical: +50 | Verified High Security: +40 | Truncated Context: +30 | Agent Failure: +40 | Unverified Critical: +25 | Unverified High: +20 | Verified Medium: +15 | Unverified Medium: +10.
  - Risk Level:
    - `CRITICAL`: score >= 80 or decision is `BLOCK`
    - `HIGH`: score >= 60
    - `MEDIUM`: score >= 30 or decision is `REVIEW`
    - `LOW`: score < 30 and decision is `MERGE`
- **Persistence & Granular Endpoints**:
  - `GET /api/v1/jobs/{jobId}/risk`: Returns active current risk assessment with explanation reasons and applied rules.
  - `GET /api/v1/jobs/{jobId}/risk/history`: Returns full historical record of previous assessments for the job.
  - `POST /api/v1/jobs/{jobId}/risk/evaluate`: Triggers deterministic re-evaluation and persists outcome idempotently.

---

## 10. Production Security Hardening, Concurrency & Explainability (Phase 3 Milestone 3.4)

- **Production Security & Authorization Boundary**:
  - **No production developer bypass**: `heimdall.security.dev-mode-allowed` defaults to `false`. The compatibility `ApiKeyAuthenticationFilter` is not an end-user authentication mechanism and is not registered in the production security chain.
  - **Browser session authentication**: Registration and login establish a server-side Spring Session JDBC session. The browser receives an HTTP-only session cookie; CSRF protection uses the `XSRF-TOKEN` cookie and `X-XSRF-TOKEN` request header. Logout invalidates the session.
  - **Tenant authorization**: Protected review and GitHub endpoints resolve the authenticated database user and current active installation/repository associations. Cross-tenant resource lookups return the same `404 Resource not found` response as missing resources.
  - **Unauthenticated Protection (`401 Unauthorized`)**: Requests lacking a valid server-side session receive HTTP `401 Unauthorized`. Public health checks and HMAC-validated webhooks remain accessible.
  - **Zero Credential Exposure**: Sensitive GitHub private keys, webhook secrets, and API credentials are kept server-side and never exposed in API DTOs or client-facing logs.

- **Risk Assessment Concurrency & Database Integrity**:
  - **PostgreSQL Partial Unique Constraint**: Flyway migration V7 creates `uk_risk_assessments_job_current` on `risk_assessments (job_id) WHERE is_current = true`. Guaranteed at the relational engine level that no race condition can ever produce multiple active assessments for the same review job.
  - **Pessimistic Locking**: `RiskAssessmentService.evaluateAndPersist()` acquires a pessimistic write lock (`findByIdForUpdate`) on the `ReviewJobEntity` during evaluation, serializing concurrent assessment requests.
  - **Atomic Archival**: `archiveCurrentForJob(jobId)` atomically sets `is_current = false` for all existing assessments of that job before saving the new assessment.
  - **Stale Overwrite Protection**: If a current assessment was assessed against the active PR head SHA and a concurrent evaluation presents an older commit SHA, the engine rejects stale overwrite.

- **Deterministic Risk Engine Edge-Case Hardening**:
  - **Unverified Low Findings (`RULE_REVIEW_UNVERIFIED_LOW_RISK`)**: Under strict fail-closed review policy, low-severity candidate findings that cannot be verified automatically force `REVIEW` and prevent automated `MERGE`.
  - **Missing Verification Records (`RULE_REVIEW_MISSING_VERIFICATION`)**: Any finding lacking a verification entity or status fails closed to `REVIEW`.
  - **Invalid or Missing Severity (`RULE_REVIEW_INVALID_SEVERITY`)**: Missing or malformed finding severities fail closed to `REVIEW`.
  - **Stale Finding Verification (`RULE_BLOCK_STALE_FINDING_VERIFICATION`)**: If a finding verification was performed against a commit SHA different from the current review job's head SHA, the engine immediately flags `BLOCK` (+100 score penalty).
  - **Agent Execution Integrity (`RULE_REVIEW_AGENT_INCOMPLETE`)**: Agent executions marked `SUCCESS` must contain valid `startedAt` and `completedAt` timestamps, and their reported `findingsCount` must strictly match the count of persisted findings in the repository.
  - **Rejected Findings Exemption**: `REJECTED` candidate findings (path traversals, missing code, hallucinated lines) contribute 0 penalty score and do not trigger `BLOCK` or `REVIEW`.

- **Decision Explainability & Risk History Console**:
  - **Plain-Language Rationale**: Real decision explanations describing why each rule fired.
  - **Deterministic Rule Explanations**: Expandable rule cards explaining what each guard evaluates and whether it represents a `BLOCK`, `REVIEW`, or `MERGE` condition.
  - **Contributing Findings Breakdown**: Distinct section listing every finding that directly contributed to the risk score or decision, complete with severity, verification status badges, file locations, and direct smooth-scroll inspection anchors.
  - **Interactive Immutable History Timeline**: Collapsible chronological view of all risk assessments for the review job, clearly distinguishing `CURRENT` from `HISTORICAL` evaluations.
  - **Assessment Comparison Diff**: Interactive comparison diff displaying score delta, decision evolution, commit SHA changes, and rule differences across evaluations.

---

## 11. Known Limitations (Phase 3 Milestone 3.4 Boundary)

- **Advisory Mode Only**: In adherence to `AGENTS.md` and project roadmap, HEIMDALL remains strictly advisory. Automated pull request merging, GitHub Check Runs auto-approval, and pull request dismissal are prohibited.
- **Single-Host Inference**: Review agents currently interface with local LM Studio / OpenAI-compatible endpoint. Distributed multi-model inference pipelines belong to future scale milestones.
- **Multi-Tenant Org RBAC**: Users must individually authorize an installation before a user-installation link is created. Fine-grained team roles and SSO remain future work. The current repository model associates a repository row with one installation ID; broader cross-installation repository sharing needs a dedicated association table before it is supported.


## 12. Multi-user GitHub workflow (implementation in progress)

- User registration and login use BCrypt and server-side JDBC sessions. The frontend uses protected routes and includes registration/login forms.
- GitHub installation initiation uses a cryptographically random state value; only its SHA-256 hash is stored. State has a ten-minute expiry and is atomically consumed in a separate transaction.
- The callback exchanges GitHub's user-authorization code for a short-lived user token and checks `GET /user/installations` before linking the installation to the authenticated HEIMDALL user. The user token is not persisted. The installation is also checked against the configured GitHub App's installations.
- A user-installation link is per HEIMDALL user. Multiple users can link the same organization installation by completing their own authorization flow; no implicit sharing is granted.
- Manual reviews persist the requesting user and selected file paths. PR metadata and changed-file membership are resolved from GitHub by the backend; client-supplied SHAs and PR metadata are not accepted by the trigger DTO.
- Review detail, findings, context, verification and risk endpoints share the job authorization boundary. Webhook jobs are visible to users with an active link to the installation; manual jobs remain associated with their requesting user.
- Installation deleted/suspended and repository added/removed webhook events update local access state. Repository access is disabled when an installation is suspended/deleted and reconciled with GitHub on reactivation.
- **Verification status**: The TypeScript project build check (`tsc -b`) passed in the development container. Vite/Vitest could not run because the ZIP's optional Rollup Linux native package is absent. Backend Maven tests could not run because Maven is not installed in the container. Live GitHub installation callback verification remains untested and requires GitHub App client credentials and matching GitHub App setup configuration.
