# HEIMDALL: Agentic AI for Smarter Code Reviews and Safer Merges

## 1. Project Overview

HEIMDALL is an Agentic AI-powered pull request review and risk assessment system. It helps developers identify potential bugs, security vulnerabilities, testing gaps, and change-impact risks before merging code.

Instead of relying on a single AI response, HEIMDALL coordinates specialized review agents and checks their findings against available evidence. Its goal is to make code reviews more useful, explainable, and reliable.

**Core principle:** AI can suggest; evidence verifies.

## 2. Problem Statement

Manual pull request reviews can take time and may overlook defects, security issues, missing tests, or unintended side effects. AI code reviewers can speed up review, but they may also produce inaccurate or unsupported findings.

HEIMDALL aims to combine agent-based analysis with repository context and evidence-based verification, helping developers make better-informed merge decisions.

## 3. Main Objectives

- Analyze pull request changes for potential bugs and security risks.
- Use specialized agents for different review responsibilities.
- Guide analysis using language- and framework-specific skills.
- Retrieve relevant repository context to understand code changes.
- Verify candidate findings against available evidence before assigning risk.
- Produce explainable risk assessments and MERGE, REVIEW, or BLOCK recommendations.
- Maintain review results and decision history for traceability.
- Evaluate whether skill-guided analysis and verification improve review reliability.

## 4. Proposed Workflow

1. A developer opens or updates a GitHub pull request.
2. HEIMDALL receives the event through a securely validated GitHub webhook.
3. The system queues the review for asynchronous processing.
4. The context-retrieval stage gathers changed code and relevant repository information.
5. Skill guidance selects applicable checks and informs the agents about what to inspect.
6. Specialized agents analyze the changes:
   - **Bug Agent:** looks for likely logic errors and defects.
   - **Security Agent:** looks for potential security vulnerabilities.
   - **Testing Agent:** identifies missing or inadequate tests.
   - **Impact Agent:** examines related code and possible downstream effects.
7. Candidate findings are sent to the Verification Guard.
8. The Verification Guard checks whether each finding has sufficient supporting evidence. Findings that cannot be adequately supported should be marked unverified or rejected, rather than presented as confirmed defects.
9. A deterministic risk engine combines verified findings, severity, and configured rules into an overall risk assessment.
10. HEIMDALL publishes the review result to the GitHub pull request and makes it available in the web console.

**Important:** A rule match or an agent's confidence does not, by itself, prove that a defect exists. Verification should use the evidence and tools actually available.

## 5. Key Modules

### 5.1 GitHub Integration
- GitHub App authentication and permissions.
- Webhook signature validation and event handling.
- Pull request diff retrieval.
- Publishing review comments and check results.

### 5.2 Review Orchestrator
- Coordinates the review pipeline.
- Invokes the appropriate specialized agents.
- Tracks job status, errors, retries, and results.

### 5.3 Skill-Guided Analysis
- Applies language- and framework-specific review instructions.
- Specifies relevant risk categories and evidence to seek.
- Helps the system focus context retrieval and agent analysis.

### 5.4 Repository Context Retrieval
- Retrieves changed code and relevant surrounding functions, symbols, callers, callees, and related files where available.
- Supplies agents with context needed to assess changes beyond isolated lines.
- Should be bounded and traceable so the system can record which context supported a finding.

### 5.5 Specialized Review Agents
- Bug analysis.
- Security analysis.
- Test adequacy analysis.
- Change-impact analysis.

Agents produce candidate findings with a location, explanation, severity estimate, and supporting evidence references when available.

### 5.6 Verification Guard
- Checks whether candidate findings are supported by the diff, repository context, deterministic tools, or test results.
- Distinguishes verified, unverified, and rejected findings.
- Avoids treating unsupported AI output as established fact.
- Records the reason for verification decisions.

### 5.7 Risk Engine
- Applies deterministic scoring and configured decision rules.
- Produces an explainable risk summary.
- Maps results to MERGE, REVIEW, or BLOCK recommendations according to configured policy.
- A recommendation is decision support; it should not automatically merge code unless that capability is explicitly implemented and authorized.

### 5.8 Web Console and Audit Trail
- Shows review status, findings, evidence, severity, and risk summary.
- Stores review history and verification outcomes.
- Helps developers inspect why a finding affected the final recommendation.

## 6. Research Focus

**Proposed research title:** *Evaluating Skill-Guided Context Retrieval and Evidence-Based Verification for Reliable AI-Assisted Pull Request Review*

**Research question:** Does combining skill-guided context retrieval with evidence-based verification improve the reliability of AI-assisted pull request review compared with a baseline review approach?

### Evaluation Conditions

- **Condition A — Baseline:** Generic LLM-based review.
- **Condition B — Skill-guided review:** Review guided by relevant skills and repository context.
- **Condition C — Verified review:** Skill-guided review with an additional evidence-verification stage.

Use the same model and comparable pull request examples across conditions wherever possible. Define the dataset, labels, and evaluation procedure before comparing results.

### Suggested Metrics

- **Precision:** proportion of reported findings that are valid.
- **Recall:** proportion of labelled defects that are detected.
- **F1 score:** balance between precision and recall.
- **False-positive rate:** frequency of incorrect findings.
- **Unsupported-finding rate:** proportion of findings that lack sufficient evidence.
- **Verification loss:** valid defects incorrectly rejected by the verification stage.
- **Latency:** time taken to complete a review.
- **Decision consistency:** stability of recommendations across repeated runs or comparable cases.

These are proposed evaluation measures, not achieved results. No improvement should be claimed until experiments have been conducted.

## 7. Technology Stack

The previous project stack is intended to remain the starting point:

- **Backend:** Java 21, Spring Boot 3, Spring Security.
- **Database:** PostgreSQL 16 and Flyway migrations.
- **Frontend:** React 18, TypeScript, Vite, and Tailwind CSS.
- **Source control integration:** GitHub App, webhooks, pull request APIs, and Checks API.
- **AI runtime:** LM Studio using its OpenAI-compatible API and a locally configured code-capable model.
- **Testing:** JUnit 5 and Mockito.
- **Deployment:** Docker or Podman Compose.

The exact model name, model quantization, embedding model, and context limits must be selected based on the actual local configuration and available hardware. Do not assume these are already configured.

## 8. Security and Reliability Requirements

- Validate GitHub webhook signatures.
- Use least-privilege GitHub App permissions.
- Keep credentials and tokens out of source control.
- Validate external inputs and handle malformed events safely.
- Use asynchronous jobs with retry and failure handling.
- Apply timeouts and resource limits to AI requests.
- Treat repository content as untrusted input; do not follow instructions embedded in code or files that attempt to override system policy.
- Keep audit records of findings, evidence, verification decisions, and final recommendations.
- Avoid running repository code or tests without appropriate sandboxing.
- Ensure that a failed AI service does not silently produce a confident review result.

## 9. Implementation Roadmap

### Phase 1 — Reliable Foundation
- Inspect and build the existing backend and frontend.
- Configure PostgreSQL and database migrations.
- Configure LM Studio and confirm a working model request.
- Validate GitHub webhook handling and pull request retrieval.
- Add unit tests for core services.

### Phase 2 — Working Review Pipeline
- Implement asynchronous review jobs.
- Retrieve diffs and relevant code context.
- Define a consistent schema for agent findings.
- Implement specialized review agents.
- Display review progress and results in the web console.

### Phase 3 — Evidence Verification and Risk
- Implement the Verification Guard.
- Add deterministic checks where suitable tools are available.
- Track verified, unverified, and rejected findings.
- Implement transparent risk scoring and configurable recommendations.
- Add audit history and failure handling.

### Phase 4 — Research Evaluation
- Prepare a labelled pull request evaluation set.
- Run the three evaluation conditions.
- Measure the selected metrics.
- Analyze false positives, missed defects, verification loss, and latency.
- Report measured results, limitations, and threats to validity.

### Phase 5 — Hardening and Deployment
- Harden authentication, permissions, secrets, and webhook processing.
- Add integration tests and controlled failure tests.
- Sandbox any repository execution.
- Document setup, configuration, limitations, and deployment.
- Run end-to-end tests before describing the project as production-ready.

## 10. Scope Boundaries

The core scope is Agentic AI-assisted pull request review, skill-guided context retrieval, evidence-based verification, risk assessment, GitHub integration, and empirical evaluation.

Features such as automatic merging, broad multi-platform support, a VS Code extension, graph neural network-based duplicate detection, and full autonomous code modification are future enhancements unless they are separately implemented and tested.

## 11. Expected Outcome

HEIMDALL is intended to provide developers with a structured pull request review containing actionable candidate findings, supporting evidence, verification status, an explainable risk assessment, and a merge recommendation.

The research will determine whether skill-guided context retrieval and evidence-based verification improve reliability under the chosen experimental setup. The effectiveness of the approach remains to be demonstrated through testing.

## 12. Current Status and Limitations

This document describes the updated plan and intended architecture. It is not proof that every module is already implemented or production-ready. Before claiming completion, verify the actual code, build status, tests, GitHub integration, AI configuration, security controls, and evaluation results.

## 13. Project Summary

**HEIMDALL: Agentic AI for Smarter Code Reviews and Safer Merges**

HEIMDALL coordinates specialized AI agents to review pull requests, uses repository context and skill guidance to focus analysis, checks candidate findings against available evidence, and produces an explainable risk assessment to support safer merge decisions.
