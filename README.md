# HEIMDALL

HEIMDALL is a browser-based, multi-user GitHub pull-request review application. Its product principle is **AI can suggest; evidence verifies**.

The application is a web product, not a desktop application. End users access the deployed frontend through a browser. The frontend communicates with a Spring Boot API, which stores application data in PostgreSQL and runs the review pipeline.

## Project structure

```text
backend/             Java 21, Spring Boot 3, REST API, Spring Security
frontend/            React 18, TypeScript, Vite, Tailwind CSS
backend/src/main/resources/db/migration/
                     Ordered Flyway SQL migrations
docs/                Architecture, API contract, roadmap, launch checklist
docker-compose.yml   Local PostgreSQL service
.env.example         Safe local-development configuration template
```

## Current capabilities

- Multi-user registration, login, server-side sessions and logout
- CSRF-protected browser API requests
- GitHub App installation association and user-scoped repository access
- Pull-request and changed-file browsing
- Selected-file review submission
- Specialized review agents and LM Studio-compatible inference
- Evidence verification, persisted audit history and deterministic risk decisions
- Review history and API-backed console pages

A feature's presence in the source is not the same as a verified live integration. Use the test and launch checklists to track what has actually been exercised.

## Requirements

- Java 21 JDK
- Maven 3.9+
- Node.js 20+ and npm
- Docker Desktop with Docker Compose (for local PostgreSQL)
- LM Studio with the configured model (for live AI review execution)
- GitHub App credentials (only for live GitHub integration)

## Local setup (Windows PowerShell)

Extract the project to a convenient path, then open PowerShell in the project root.

```powershell
Copy-Item .env.example .env
```

Edit `.env` for local configuration. `.env.example` contains placeholders for GitHub credentials. Do not put private keys or secrets in the ZIP, frontend, Git repository, or screenshots.

### Start PostgreSQL

```powershell
docker compose up -d postgres
docker compose ps
```

Wait until `heimdall-postgres` is healthy. PostgreSQL is exposed on `localhost:5433` by default.

### Load environment variables and start the backend

Spring Boot does not automatically load the root `.env` file. Load it into the current PowerShell process:

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^\s*([^#][^=]*)=(.*)$') {
        $name = $matches[1].Trim()
        $value = $matches[2].Trim().Trim('"')
        [Environment]::SetEnvironmentVariable($name, $value, 'Process')
    }
}
```

Then:

```powershell
cd backend
mvn clean test
mvn spring-boot:run
```

Flyway applies pending migrations at startup. The database schema phase is application capability metadata; Flyway migration versions are tracked independently in `flyway_schema_history`.

Check:

- `http://localhost:8080/actuator/health`
- `http://localhost:8080/api/v1/system/health`
- `http://localhost:8080/api/v1/system/ready`

### Install frontend dependencies and start the browser app

Open a second PowerShell window:

```powershell
cd path\to\Heimdall\frontend
npm ci
npm test
npm run build
npm run dev
```

Open `http://localhost:5173` in your browser. In local development, leave `VITE_API_BASE_URL` empty so Vite proxies `/api` to `http://localhost:8080`. This keeps the browser API calls same-origin for session cookies and CSRF.

## Authentication and browser security

- Browser authentication uses server-side Spring Session JDBC sessions, not bearer tokens stored in browser storage.
- The browser sends the HttpOnly session cookie automatically (`credentials: include`).
- State-changing API calls use the `XSRF-TOKEN` cookie and `X-XSRF-TOKEN` header.
- Logout invalidates the server-side session.
- Production must use HTTPS, `SESSION_COOKIE_SECURE=true`, explicit `CORS_ALLOWED_ORIGINS`, and the deployed `HEIMDALL_FRONTEND_URL`.
- Keep `HEIMDALL_SECURITY_DEV_MODE=false`.

See [docs/auth-and-api-contract.md](docs/auth-and-api-contract.md) for the current frontend/backend contract.

## GitHub App credentials

Before enabling live GitHub integration, rotate any previously exposed GitHub App private key and webhook secret. Add newly generated credentials only to your local `.env` or the deployment's secret manager. Never add actual credentials to `.env.example` or a distributable ZIP.

See [docs/github-app-setup.md](docs/github-app-setup.md).

## Database migration policy

- Keep applied Flyway migrations immutable.
- Add a new numbered migration for corrections to an already-applied schema or metadata.
- Validate a fresh database and an existing database with pending migrations before release.
- Do not delete the PostgreSQL volume unless you intentionally want to destroy local database data.

## Verification

Backend:

```powershell
cd backend
mvn clean test
```

Frontend:

```powershell
cd frontend
npm ci
npm test
npm run build
```

The checks must be run in an environment with Maven dependencies and npm packages available. Do not treat source inspection or a successful frontend build as proof that the full backend, database, GitHub integration, or end-to-end workflow works.

## Deployment model

Deploy the frontend as a static web application and the backend as a hosted Spring Boot service, with PostgreSQL as the managed database. Configure the frontend API base URL or a same-origin reverse proxy, HTTPS, secure session cookies, CORS, and secrets in the hosting environment. End users only need a browser and the HEIMDALL URL; they do not install HEIMDALL locally.
