-- Persist manual review ownership and the exact file selection submitted by a user.
ALTER TABLE review_jobs ADD COLUMN requested_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL;
CREATE INDEX ix_review_jobs_requested_by_user ON review_jobs(requested_by_user_id, created_at DESC);

CREATE TABLE review_job_selected_files (
    review_job_id UUID NOT NULL REFERENCES review_jobs(id) ON DELETE CASCADE,
    selection_order INTEGER NOT NULL,
    file_path VARCHAR(1024) NOT NULL,
    PRIMARY KEY (review_job_id, file_path),
    CONSTRAINT uk_review_job_selected_file_order UNIQUE (review_job_id, selection_order)
);

UPDATE system_info SET info_value = '9', updated_at = NOW() WHERE info_key = 'schema.phase';
