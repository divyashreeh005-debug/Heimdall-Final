-- Flyway Migration V7: Enforce Single Current Risk Assessment Constraint
-- Schema Phase: 3

-- Partial unique index ensures at most one active (is_current = true) risk assessment per job
CREATE UNIQUE INDEX IF NOT EXISTS uk_risk_assessments_job_current
    ON risk_assessments (job_id)
    WHERE is_current = true;

UPDATE system_info SET info_value = '3' WHERE info_key = 'schema.phase';
