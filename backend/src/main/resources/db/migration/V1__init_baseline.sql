-- Phase 1 baseline migration: verifies Flyway execution and tracks
-- environment/data-mode metadata without prematurely locking domain tables.
CREATE TABLE IF NOT EXISTS platform_metadata (
    meta_key VARCHAR(64) NOT NULL,
    meta_value VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (meta_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO platform_metadata (meta_key, meta_value)
VALUES
    ('schema_phase', 'PHASE_1_FOUNDATION'),
    ('data_mode', 'SAMPLE')
ON DUPLICATE KEY UPDATE
    meta_value = VALUES(meta_value);
