ALTER TABLE repositories ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;
CREATE INDEX ix_repositories_installation_active ON repositories(installation_id, active);
