-- Keep schema.phase aligned with the application capability phase, not the Flyway version.
-- Phase 3 includes evidence verification and deterministic risk assessment.
-- Flyway migration version is tracked separately in flyway_schema_history.
UPDATE system_info
SET info_value = '3',
    updated_at = NOW()
WHERE info_key = 'schema.phase';
