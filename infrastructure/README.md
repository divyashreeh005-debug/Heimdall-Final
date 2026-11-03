# Infrastructure

Phase 0 uses Docker Compose for a local PostgreSQL 16 instance.

The Compose file lives at the repository root (`docker-compose.yml`) so `docker compose up` can be run from the project root. Persistent data is stored in the named volume `heimdall_pgdata`.

Later phases can add API, worker, and console services here without changing the application modules.
