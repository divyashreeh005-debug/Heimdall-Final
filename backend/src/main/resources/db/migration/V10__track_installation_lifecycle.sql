ALTER TABLE user_github_installations ADD COLUMN status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE user_github_installations ADD COLUMN revoked_at TIMESTAMPTZ;
ALTER TABLE user_github_installations ADD COLUMN suspended_at TIMESTAMPTZ;
CREATE INDEX ix_user_installations_status ON user_github_installations(user_id, status);
