# ADR 0002 — Health and readiness before agents

## Status

Accepted for Phase 0.

## Context

A dashboard that invents pull requests or risk scores would hide missing integrations.

## Decision

Phase 0 exposes only:

1. Process health
2. PostgreSQL readiness, including a Flyway-managed `system_info` row
3. Explicit `not_implemented` capability labels for later work

## Consequences

Frontend error and empty states are first-class. Failed database connectivity must surface as readiness failure, not as a fake successful review.
