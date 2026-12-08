-- =============================================================================
-- V18: Fluxo de aprovação de cadastro pelo Administrador Global (SUPER_ADMIN)
-- =============================================================================

ALTER TABLE tb_workspaces
    ADD COLUMN IF NOT EXISTS approval_status VARCHAR(20) NOT NULL DEFAULT 'APPROVED';

ALTER TABLE tb_users
    ADD COLUMN IF NOT EXISTS approval_status VARCHAR(20) NOT NULL DEFAULT 'APPROVED';

-- Impede que cadastros pendentes (active = FALSE, approval_status = 'PENDING')
-- tenham seu username ou e-mail reutilizados por outro cadastro antes da análise
DROP INDEX IF EXISTS uq_users_username_active;
CREATE UNIQUE INDEX uq_users_username_active
    ON tb_users (username)
    WHERE active = TRUE OR approval_status = 'PENDING';

DROP INDEX IF EXISTS uq_users_email_active;
CREATE UNIQUE INDEX uq_users_email_active
    ON tb_users (LOWER(TRIM(email)))
    WHERE active = TRUE OR approval_status = 'PENDING';

CREATE INDEX IF NOT EXISTS idx_users_approval_status ON tb_users(approval_status);
CREATE INDEX IF NOT EXISTS idx_workspaces_approval_status ON tb_workspaces(approval_status);
