CREATE TABLE github_install_states (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    state_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX ix_github_install_states_user_expiry ON github_install_states(user_id, expires_at);
CREATE INDEX ix_github_install_states_expiry ON github_install_states(expires_at);

UPDATE system_info SET info_value = '12', updated_at = NOW() WHERE info_key = 'schema.phase';
