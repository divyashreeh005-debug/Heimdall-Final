# HEIMDALL roadmap

This roadmap tracks delivery progress across all development phases. Completed milestones reflect real verified code in the repository.

## Phase 0 — Architecture and project foundation (Completed)

- Monorepo layout, Spring Boot API, React console, PostgreSQL, Flyway, Docker Compose
- Health and readiness from real dependencies
- Tests and setup documentation

## Phase 1 — Reliable ingestion (Completed)

- GitHub App authentication and least-privilege permissions
- Webhook signature validation and safe event handling
- Pull request diff retrieval
- Asynchronous review job queue with retries
- Unit tests for ingestion services

## Phase 2 — Working review pipeline (Completed)

- Milestone 2.1: Repository Context Engine (Completed)
- Milestone 2.2: Agent Architecture Foundation & Orchestrator (Completed)
- Milestone 2.3: Specialized Review Agents (BugDetectionAgent & SecurityReviewAgent) (Completed)
- Milestone 2.4: Local LLM Provider Integration & Live Inference Verification (Completed with LM Studio Qwen2.5-Coder-7B-Instruct)
- Milestone 2.5: Review Results API & Console Display (Completed)

## Phase 3 — Evidence verification and risk (Completed)

- Milestone 3.1: Evidence Verification Guard (Completed)
- Milestone 3.2: Verification Persistence and Audit Trail (Completed)
- Milestone 3.3: Deterministic Risk Engine (MERGE / REVIEW / BLOCK) (Completed)
- Milestone 3.4: Risk History, Decision Explainability & Security Hardening (Completed)

## Phase 4 — Multi-user GitHub workflow (In progress)

- User registration, login and server-side sessions
- Per-user GitHub App installation authorization and association
- User-scoped repository and pull request browsing
- Selected-file review submission and persistence
- Review ownership, tenant isolation and installation lifecycle synchronization
- Frontend integration and end-to-end workflow tests

## Phase 5 — Research evaluation (Planned)

- Labelled pull request dataset
- Conditions A (baseline), B (skill-guided), C (verified)
- Precision, recall, F1, unsupported-finding rate, verification loss, latency
- Report measured results only

## Phase 6 — Hardening and deployment (Planned)

- Secrets, permissions, sandboxing, integration and failure tests
- Deployment documentation
- End-to-end verification before any production claim

## Out of scope unless separately approved

Automatic merging, multi-platform VCS beyond GitHub, IDE extensions, and autonomous code modification.
