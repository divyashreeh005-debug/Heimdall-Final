-- HEIMDALL Phase 2 Milestone 2.2: Agent Architecture Foundation and Findings Storage

CREATE TABLE agent_executions (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    job_id                  UUID NOT NULL REFERENCES review_jobs(id) ON DELETE CASCADE,
    agent_id                VARCHAR(64) NOT NULL,
    agent_type              VARCHAR(32) NOT NULL,
    status                  VARCHAR(32) NOT NULL CHECK (status IN ('QUEUED', 'IN_PROGRESS', 'SUCCESS', 'FAILED', 'TIMED_OUT', 'CANCELLED')),
    started_at              TIMESTAMPTZ NOT NULL,
    completed_at            TIMESTAMPTZ,
    duration_ms             BIGINT,
    error_message           TEXT,
    findings_count          INTEGER NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_agent_executions_job_agent UNIQUE (job_id, agent_id)
);

CREATE TABLE review_findings (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    execution_id            UUID NOT NULL REFERENCES agent_executions(id) ON DELETE CASCADE,
    job_id                  UUID NOT NULL REFERENCES review_jobs(id) ON DELETE CASCADE,
    agent_type              VARCHAR(32) NOT NULL,
    title                   VARCHAR(256) NOT NULL,
    description             TEXT NOT NULL,
    severity                VARCHAR(32) NOT NULL CHECK (severity IN ('INFO', 'LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    confidence              NUMERIC(3, 2) NOT NULL CHECK (confidence >= 0.00 AND confidence <= 1.00),
    file_path               VARCHAR(512) NOT NULL,
    start_line              INTEGER NOT NULL CHECK (start_line > 0),
    end_line                INTEGER NOT NULL CHECK (end_line >= start_line),
    evidence_snippet        TEXT NOT NULL,
    reasoning_summary       TEXT NOT NULL,
    suggested_remediation   TEXT NOT NULL,
    verification_status     VARCHAR(32) NOT NULL CHECK (verification_status IN ('UNVERIFIED', 'VERIFIED', 'REJECTED')),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX ix_agent_executions_job ON agent_executions(job_id);
CREATE INDEX ix_review_findings_execution ON review_findings(execution_id);
CREATE INDEX ix_review_findings_job ON review_findings(job_id);
CREATE INDEX ix_review_findings_file ON review_findings(file_path);
