-- HEIMDALL Phase 3 Milestone 3.2: Verification Persistence and Audit Trail

CREATE TABLE finding_verifications (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    finding_id              UUID NOT NULL REFERENCES review_findings(id) ON DELETE CASCADE,
    job_id                  UUID NOT NULL REFERENCES review_jobs(id) ON DELETE CASCADE,
    status                  VARCHAR(32) NOT NULL CHECK (status IN ('UNVERIFIED', 'VERIFIED', 'REJECTED')),
    verification_method     VARCHAR(64) NOT NULL,
    reason                  TEXT NOT NULL,
    evidence_references     TEXT,
    commit_sha              VARCHAR(64) NOT NULL,
    verifier_version        VARCHAR(32) NOT NULL,
    changed_line_overlap    BOOLEAN NOT NULL DEFAULT FALSE,
    context_truncated       BOOLEAN NOT NULL DEFAULT FALSE,
    verified_at             TIMESTAMPTZ NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_finding_verifications_finding UNIQUE (finding_id)
);

CREATE TABLE verification_audit_log (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    finding_id              UUID NOT NULL REFERENCES review_findings(id) ON DELETE CASCADE,
    job_id                  UUID NOT NULL REFERENCES review_jobs(id) ON DELETE CASCADE,
    previous_status         VARCHAR(32),
    new_status              VARCHAR(32) NOT NULL CHECK (new_status IN ('UNVERIFIED', 'VERIFIED', 'REJECTED')),
    verification_method     VARCHAR(64) NOT NULL,
    reason                  TEXT NOT NULL,
    commit_sha              VARCHAR(64) NOT NULL,
    verifier_version        VARCHAR(32) NOT NULL,
    action                  VARCHAR(32) NOT NULL,
    recorded_at             TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX ix_finding_verifications_job ON finding_verifications(job_id);
CREATE INDEX ix_finding_verifications_status ON finding_verifications(status);
CREATE INDEX ix_finding_verifications_commit ON finding_verifications(commit_sha);
CREATE INDEX ix_verification_audit_log_finding ON verification_audit_log(finding_id);
CREATE INDEX ix_verification_audit_log_job ON verification_audit_log(job_id);
CREATE INDEX ix_verification_audit_log_recorded ON verification_audit_log(recorded_at);

UPDATE system_info SET info_value = '3', updated_at = NOW() WHERE info_key = 'schema.phase';
