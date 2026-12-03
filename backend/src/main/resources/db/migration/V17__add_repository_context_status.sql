ALTER TABLE context_file_entries
    DROP CONSTRAINT IF EXISTS context_file_entries_status_check;

ALTER TABLE context_file_entries
    ADD CONSTRAINT context_file_entries_status_check
    CHECK (status IN (
        'RETRIEVED',
        'DIFF_ONLY',
        'EXCLUDED_BINARY',
        'EXCLUDED_SENSITIVE',
        'EXCLUDED_TOO_LARGE',
        'EXCLUDED_UNSUPPORTED',
        'FETCH_FAILED',
        'REPOSITORY_CONTEXT'
    ));
