# ADR 0001 — Java/React/PostgreSQL foundation

## Status

Accepted for Phase 0.

## Context

HEIMDALL needs a testable application foundation before GitHub ingestion or local-model review agents are added.

## Decision

- Backend: Java 21, Spring Boot 3, Maven, Flyway, PostgreSQL 16
- Frontend: React 18, TypeScript, Vite, Tailwind CSS
- Local database: Docker Compose
- API versioning: `/api/v1`
- Inference and GitHub stay out of Phase 0

## Consequences

The console can only display live health/readiness and labelled upcoming work. Review findings cannot appear until later phases produce them from real pipeline data.
