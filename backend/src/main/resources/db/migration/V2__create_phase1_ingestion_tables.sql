-- HEIMDALL Phase 1: Secure Ingestion Schema

-- Webhook delivery audit & idempotency
CREATE TABLE webhook_deliveries (
    delivery_id             VARCHAR(128) PRIMARY KEY,
    event_type              VARCHAR(64) NOT NULL,
    action                  VARCHAR(64),
    repository_full_name    VARCHAR(255),
    status                  VARCHAR(32) NOT NULL,
    error_message           TEXT,
    received_at             TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- GitHub Repositories connected via GitHub App installations
CREATE TABLE repositories (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    github_repo_id          BIGINT NOT NULL UNIQUE,
    owner                   VARCHAR(128) NOT NULL,
    name                    VARCHAR(128) NOT NULL,
    full_name               VARCHAR(255) NOT NULL UNIQUE,
    installation_id         BIGINT NOT NULL,
    default_branch          VARCHAR(128) NOT NULL DEFAULT 'main',
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Ingested Pull Requests
CREATE TABLE pull_requests (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    repository_id           UUID NOT NULL REFERENCES repositories(id) ON DELETE CASCADE,
    github_pr_id            BIGINT NOT NULL,
    pr_number               INTEGER NOT NULL,
    title                   VARCHAR(512) NOT NULL,
    author_login            VARCHAR(128) NOT NULL,
    base_ref                VARCHAR(128) NOT NULL,
    base_sha                VARCHAR(64) NOT NULL,
    head_ref                VARCHAR(128) NOT NULL,
    head_sha                VARCHAR(64) NOT NULL,
    state                   VARCHAR(32) NOT NULL DEFAULT 'open',
    html_url                VARCHAR(512),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_pull_requests_repo_number UNIQUE (repository_id, pr_number)
);

-- Asynchronous Ingestion & Review Jobs
CREATE TABLE review_jobs (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    repository_id           UUID NOT NULL REFERENCES repositories(id) ON DELETE CASCADE,
    pull_request_id         UUID NOT NULL REFERENCES pull_requests(id) ON DELETE CASCADE,
    pr_number               INTEGER NOT NULL,
    head_sha                VARCHAR(64) NOT NULL,
    base_sha                VARCHAR(64) NOT NULL,
    trigger_event           VARCHAR(64) NOT NULL,
    delivery_id             VARCHAR(128) NOT NULL REFERENCES webhook_deliveries(delivery_id),
    status                  VARCHAR(32) NOT NULL CHECK (status IN ('QUEUED', 'IN_PROGRESS', 'COMPLETED', 'FAILED')),
    attempt_count           INTEGER NOT NULL DEFAULT 0,
    error_message           TEXT,
    diff_content            TEXT,
    diff_size_bytes         INTEGER,
    diff_truncated          BOOLEAN NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at            TIMESTAMPTZ,
    CONSTRAINT uk_review_jobs_repo_pr_sha UNIQUE (repository_id, pr_number, head_sha)
);

-- Indexes for performance & query patterns
CREATE INDEX ix_review_jobs_status ON review_jobs(status);
CREATE INDEX ix_review_jobs_created_at ON review_jobs(created_at DESC);
CREATE INDEX ix_pull_requests_head_sha ON pull_requests(head_sha);
CREATE INDEX ix_webhook_deliveries_received_at ON webhook_deliveries(received_at DESC);

-- Update schema phase indicator in system_info
UPDATE system_info SET info_value = '1', updated_at = NOW() WHERE info_key = 'schema.phase';
