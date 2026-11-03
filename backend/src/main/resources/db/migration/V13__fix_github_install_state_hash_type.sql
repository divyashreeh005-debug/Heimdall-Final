ALTER TABLE github_install_states
    ALTER COLUMN state_hash TYPE VARCHAR(64)
    USING RTRIM(state_hash)::VARCHAR(64);

UPDATE system_info
SET info_value = '13', updated_at = NOW()
WHERE info_key = 'schema.phase';
