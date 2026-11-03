CREATE TABLE system_info (
    id UUID PRIMARY KEY,
    info_key VARCHAR(128) NOT NULL UNIQUE,
    info_value TEXT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO system_info (id, info_key, info_value, updated_at)
VALUES (
    '00000000-0000-0000-0000-000000000001',
    'schema.phase',
    '0',
    NOW()
);
