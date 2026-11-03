# HEIMDALL local setup and manual testing

This package is a development candidate. Run the local checks below before relying on it. GitHub connection requires your own rotated GitHub App credentials; no secrets are included in this archive.

## 1. Requirements

- Java 21
- Maven 3.9+
- Node.js 20+ and npm
- Docker Desktop with Docker Compose
- LM Studio (only needed for AI review execution)

## 2. Extract and configure

Extract the ZIP to a short path, for example `C:\Projects\Heimdall`.

From the project root in PowerShell:

```powershell
Copy-Item .env.example .env
```

Edit `.env`. Keep the local PostgreSQL values for development. Do not commit `.env` or any `.pem` key. The `.env.example` contains placeholders only.

Important: Docker Compose reads the root `.env`, but Spring Boot does not automatically load an arbitrary `.env` file. Load it into the backend PowerShell process before starting Spring Boot (see step 4).

## 3. Start PostgreSQL

From the project root:

```powershell
docker compose up -d postgres
docker compose ps
```

Wait until `heimdall-postgres` is healthy. The database is published on `localhost:5433`.

## 4. Start the backend

Open a new PowerShell window:

```powershell
cd C:\Projects\Heimdall
Get-Content .env | ForEach-Object {
    if ($_ -match '^\s*([^#][^=]*)=(.*)$') {
        $name = $matches[1].Trim()
        $value = $matches[2].Trim().Trim('"')
        [Environment]::SetEnvironmentVariable($name, $value, 'Process')
    }
}
cd backend
mvn clean test
mvn spring-boot:run
```

The first command runs the backend tests; fix any failures before proceeding. The second starts the backend. Flyway applies migrations on startup.

Check:

- `http://localhost:8080/actuator/health`
- `http://localhost:8080/api/v1/system/health`
- `http://localhost:8080/api/v1/system/ready`

## 5. Start the frontend

Open another PowerShell window:

```powershell
cd C:\Projects\Heimdall\frontend
npm ci
npm run build
npm test
npm run dev
```

Open `http://localhost:5173`.

## 6. GitHub App configuration

Do not enable live GitHub connection until you have rotated the previously exposed private key and webhook secret.

In GitHub Developer Settings for the existing HEIMDALL GitHub App:

- Generate a replacement private key and revoke the exposed key.
- Rotate the webhook secret.
- Configure the App client ID and client secret required by the user-authorization installation flow.
- Enable the user authorization during installation option required by the callback implementation.
- Set the setup callback URL to `http://localhost:8080/api/v1/auth/github/callback` for local development, if that is the configured callback path in the app.
- Ensure the App slug in `.env` matches the actual GitHub App slug.
- Keep the App ID, client ID, private key, client secret and webhook secret only in the local `.env` / environment variables.

For local webhook delivery, configure your webhook forwarder to send events to `http://localhost:8080/api/v1/webhooks/github` and use the same newly rotated webhook secret in GitHub and the backend environment.

## 7. Manual multi-user test checklist

Use two separate browser profiles (or one normal and one private window):

1. Register user A and log in.
2. Register user B in the other profile and log in.
3. Confirm an unauthenticated browser cannot access protected pages or APIs.
4. Connect GitHub as user A and confirm only A's authorized installation/repositories appear.
5. Browse a repository, open PRs and changed files.
6. Select a subset of changed files and start a review; verify only those files are included in the manual review context.
7. Confirm user B cannot access A's repositories, jobs, findings or risk assessments by changing URL IDs or API parameters.
8. Confirm logout invalidates the session.
9. Test installation suspension, deletion, repository removal and repository addition using GitHub App events or a controlled test installation.
10. Confirm webhook-triggered reviews are visible only to users authorized for the relevant installation.

## 8. Security reminders

- Do not put `.env`, `.pem`, private keys, client secrets or webhook secrets in ZIPs, Git commits, screenshots or chat messages.
- `HEIMDALL_SECURITY_DEV_MODE` must remain `false` for normal local multi-user testing and must never be enabled in production.
- Local PostgreSQL credentials in `.env.example` are development-only.
- Do not expose the backend publicly until HTTPS, secure cookie settings, CSRF, CORS, authentication, authorization and webhook handling have been reviewed.

## Verification status

The TypeScript project-reference compilation (`tsc -b`) passed in the packaging environment. The frontend Vitest run could not start because the Linux Rollup native optional dependency was missing. Backend Maven tests were not run because Maven was unavailable in the packaging environment. Run all commands above on the Windows development machine and treat failures as unresolved until fixed.
