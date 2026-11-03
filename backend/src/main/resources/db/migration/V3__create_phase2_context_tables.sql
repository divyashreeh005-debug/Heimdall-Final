-- HEIMDALL Phase 2 Milestone 2.1: Repository Context Storage

CREATE TABLE pull_request_contexts (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    job_id                  UUID NOT NULL REFERENCES review_jobs(id) ON DELETE CASCADE,
    repository_id           UUID NOT NULL REFERENCES repositories(id) ON DELETE CASCADE,
    pull_request_id         UUID NOT NULL REFERENCES pull_requests(id) ON DELETE CASCADE,
    pr_number               INTEGER NOT NULL,
    base_sha                VARCHAR(64) NOT NULL,
    head_sha                VARCHAR(64) NOT NULL,
    total_files_changed     INTEGER NOT NULL DEFAULT 0,
    retrieved_files_count   INTEGER NOT NULL DEFAULT 0,
    total_context_bytes     INTEGER NOT NULL DEFAULT 0,
    truncated               BOOLEAN NOT NULL DEFAULT FALSE,
    truncation_reason       TEXT,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_pr_contexts_job UNIQUE (job_id)
);

CREATE TABLE context_file_entries (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    context_id              UUID NOT NULL REFERENCES pull_request_contexts(id) ON DELETE CASCADE,
    file_path               VARCHAR(512) NOT NULL,
    old_file_path           VARCHAR(512),
    change_type             VARCHAR(32) NOT NULL CHECK (change_type IN ('ADDED', 'MODIFIED', 'RENAMED', 'DELETED', 'COPIED', 'UNKNOWN')),
    language                VARCHAR(64),
    source_content          TEXT,
    patch_snippet           TEXT,
    changed_line_ranges     TEXT,
    retrieved_line_ranges   TEXT,
    status                  VARCHAR(32) NOT NULL CHECK (status IN ('RETRIEVED', 'DIFF_ONLY', 'EXCLUDED_BINARY', 'EXCLUDED_SENSITIVE', 'EXCLUDED_TOO_LARGE', 'EXCLUDED_UNSUPPORTED', 'FETCH_FAILED')),
    status_detail           TEXT,
    byte_size               INTEGER NOT NULL DEFAULT 0,
    is_truncated            BOOLEAN NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX ix_pr_contexts_repo_pr ON pull_request_contexts(repository_id, pr_number);
CREATE INDEX ix_context_file_entries_context ON context_file_entries(context_id);

-- Update schema.phase indicator in system_info to reflect Phase 2 progress
UPDATE system_info SET info_value = '2', updated_at = NOW() WHERE info_key = 'schema.phase';
