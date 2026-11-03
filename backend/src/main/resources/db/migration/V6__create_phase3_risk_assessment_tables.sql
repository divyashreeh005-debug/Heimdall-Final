-- Flyway Migration V6: Phase 3 Risk Assessment Engine
-- Schema Phase: 3

CREATE TABLE IF NOT EXISTS risk_assessments (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL REFERENCES review_jobs(id) ON DELETE CASCADE,
    repository_id UUID NOT NULL REFERENCES repositories(id) ON DELETE CASCADE,
    decision VARCHAR(32) NOT NULL,
    risk_level VARCHAR(32) NOT NULL,
    risk_score INTEGER NOT NULL,
    decision_reasons TEXT NOT NULL,
    contributing_finding_ids TEXT,
    applied_rule_identifiers TEXT NOT NULL,
    commit_sha VARCHAR(64) NOT NULL,
    engine_version VARCHAR(32) NOT NULL,
    is_current BOOLEAN NOT NULL DEFAULT true,
    assessed_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_risk_assessments_job_current ON risk_assessments (job_id, is_current);
CREATE INDEX IF NOT EXISTS idx_risk_assessments_repo ON risk_assessments (repository_id);
CREATE INDEX IF NOT EXISTS idx_risk_assessments_assessed_at ON risk_assessments (assessed_at DESC);

UPDATE system_info SET info_value = '3' WHERE info_key = 'schema.phase';
