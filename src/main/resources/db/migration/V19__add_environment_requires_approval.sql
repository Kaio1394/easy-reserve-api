-- =============================================================================
-- V19: Aprovação de reservas por ADMIN/OWNER e flag requires_approval no ambiente
-- =============================================================================

ALTER TABLE tb_environments
    ADD COLUMN IF NOT EXISTS requires_approval BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX IF NOT EXISTS idx_reservations_status_start_time
    ON tb_reservations(status, start_time)
    WHERE active = TRUE;
