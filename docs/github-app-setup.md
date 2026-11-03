# GitHub App Setup & Test Repository Guide (Phase 1)

This guide documents the exact setup steps required to create a test GitHub App with least-privilege permissions, install it on a dedicated test repository, and connect it to HEIMDALL.

---

## 1. Create the GitHub App

1. In GitHub, navigate to **Settings** > **Developer settings** > **GitHub Apps** > **New GitHub App**.
2. Configure basic settings:
   - **GitHub App name**: `heimdall-review-local` (must be unique across GitHub).
   - **Homepage URL**: `http://localhost:5173` (or your organization URL).
3. Configure the Webhook:
   - Check **Active**.
   - **Webhook URL**: Your publicly accessible endpoint forwarding to HEIMDALL:
     ```
     https://<your-tunnel-domain>/api/v1/webhooks/github
     ```
     *(For local development, use tools such as `smee.io`, `ngrok`, or `cloudflared` to forward webhooks to `http://localhost:8080/api/v1/webhooks/github`).*
   - **Webhook secret**: Generate a secure secret (e.g. via PowerShell: `[Convert]::ToHexString((1..32 | ForEach-Object { Get-Random -Maximum 256 } | ForEach-Object { [byte]$_ }))`).
4. Configure Least-Privilege Permissions:
   - **Repository permissions**:
     - `Pull requests`: **Read-only** *(allows reading PR titles, metadata, and unified diffs)*.
     - `Metadata`: **Read-only** *(mandatory default for repository name, owner, and default branch)*.
     - All other permissions must remain set to **No access**.
5. Subscribe to Events:
   - Under **Subscribe to events**, select **Pull request**.
6. Where can this GitHub App be installed?
   - Select **Only on this account** (for testing).
7. Click **Create GitHub App**.

---

## 2. Generate and Download Private Key

1. On the newly created App's settings page, scroll down to the **Private keys** section.
2. Click **Generate a private key**.
3. A `.pem` file will be downloaded to your machine (e.g., `heimdall-review-local.2026-10-29.private-key.pem`).
4. Note your **App ID** displayed at the top of the General settings page (e.g., `1234567`).

---

## 3. Install the App on a Dedicated Test Repository

1. Create a dedicated private or public test repository in your GitHub account (e.g. `heimdall-test-sandbox`).
2. In your GitHub App settings, click **Install App** in the left sidebar.
3. Next to your account, click **Install**.
4. Select **Only select repositories** and pick `heimdall-test-sandbox`.
5. Click **Install**.
6. The browser URL will now display your Installation ID:
   `https://github.com/settings/installations/<INSTALLATION_ID>`

---

## 4. Configure HEIMDALL Environment

In your repository root `.env` file (copied from `.env.example`):

```env
# GitHub App Configuration
GITHUB_APP_ID=1234567
GITHUB_APP_PRIVATE_KEY_PATH=C:/path/to/heimdall-review-local.private-key.pem
# OR provide raw PEM content with linebreaks:
# GITHUB_APP_PRIVATE_KEY="-----BEGIN RSA PRIVATE KEY-----\n..."
GITHUB_WEBHOOK_SECRET=your-chosen-webhook-secret
GITHUB_API_BASE_URL=https://api.github.com
GITHUB_MAX_DIFF_BYTES=2097152
GITHUB_MAX_RETRIES=3
```

---

## 5. Verify Ingestion End-to-End

1. Start PostgreSQL: `docker compose up -d postgres`
2. Start the Backend:
   ```powershell
   cd backend
   $env:JAVA_HOME = "C:\Program Files\Microsoft\jdk-21.0.13.21-hotspot"
   $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
   mvn spring-boot:run
   ```
3. Start the Frontend:
   ```powershell
   cd frontend
   npm run dev
   ```
4. Verify System Health:
   - Visit `http://localhost:5173/`
   - The **github** component check will report:
     `GitHub App configured (App ID: 1234567)`.
5. Trigger an Event:
   - Create a new branch in `heimdall-test-sandbox`, commit a small code change, and open a pull request.
   - GitHub sends an `opened` event to your webhook URL.
   - HEIMDALL validates `X-Hub-Signature-256`, creates records in `repositories`, `pull_requests`, and `review_jobs`, and asynchronously fetches the unified diff using an installation token.
6. Verify in Console:
   - Open `http://localhost:5173/jobs` to inspect the real job status (`COMPLETED`), commit SHA, and diff size.
7. Verify Idempotency:
   - Go to your GitHub App settings > **Advanced** > **Recent Deliveries**.
   - Select the delivery and click **Redeliver**.
   - HEIMDALL detects the existing delivery ID and returns HTTP 200 `DUPLICATE` without creating a duplicate job.


## User installation association

For per-user installation association, configure the GitHub App's Client ID and Client Secret and enable the App's user authorization during installation. Set the App Setup URL to the backend callback endpoint, for example `http://localhost:8080/api/v1/auth/github/callback` for local development. Configure `GITHUB_APP_SLUG`, `GITHUB_APP_CLIENT_ID`, `GITHUB_APP_CLIENT_SECRET`, and `GITHUB_APP_SETUP_CALLBACK_URL` on the backend only. The callback expects GitHub to return `installation_id`, `state`, and the user authorization `code`. HEIMDALL consumes state once and checks the installation against both the configured App and the authorizing GitHub user's accessible installations.
