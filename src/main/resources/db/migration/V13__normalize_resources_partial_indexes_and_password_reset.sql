-- =============================================================================
-- V13: Normalização de Recursos (tb_resources -> tb_environment_resources),
--      Partial Unique Indexes (WHERE active = TRUE), índice composto de reservas
--      e tabela de tokens de recuperação de senha (tb_password_reset_tokens).
-- =============================================================================

-- 1. Cria a tabela normalizada de catálogo de recursos por workspace
CREATE TABLE tb_resources (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL,
    name VARCHAR(255) NOT NULL,
    weight DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_resources_workspace FOREIGN KEY (workspace_id) REFERENCES tb_workspaces(id) ON DELETE RESTRICT
);

CREATE INDEX idx_resources_workspace_id ON tb_resources(workspace_id);
CREATE UNIQUE INDEX uq_resources_workspace_name_active
    ON tb_resources (workspace_id, LOWER(TRIM(name)))
    WHERE active = TRUE;

-- 2. Migra os itens de catálogo ativos (environment_id IS NULL AND active = TRUE) preservando os IDs
INSERT INTO tb_resources (id, workspace_id, name, weight, active, created_at, updated_at)
SELECT DISTINCT ON (workspace_id, LOWER(TRIM(name)))
    id,
    workspace_id,
    TRIM(name),
    COALESCE(weight, 1.0),
    TRUE,
    created_at,
    updated_at
FROM tb_environment_resources
WHERE environment_id IS NULL AND active = TRUE
ORDER BY workspace_id, LOWER(TRIM(name)), updated_at DESC;

-- 3. Migra os itens de catálogo inativos (environment_id IS NULL AND active = FALSE) preservando os IDs
INSERT INTO tb_resources (id, workspace_id, name, weight, active, created_at, updated_at)
SELECT
    id,
    workspace_id,
    TRIM(name),
    COALESCE(weight, 1.0),
    FALSE,
    created_at,
    updated_at
FROM tb_environment_resources
WHERE environment_id IS NULL AND active = FALSE;

-- 4. Garante que qualquer recurso alocado em sala cujo nome ainda não exista no catálogo ganhe um registro em tb_resources
INSERT INTO tb_resources (workspace_id, name, weight, active, created_at, updated_at)
SELECT DISTINCT ON (er.workspace_id, LOWER(TRIM(er.name)))
    er.workspace_id,
    TRIM(er.name),
    COALESCE(er.weight, 1.0),
    er.active,
    er.created_at,
    er.updated_at
FROM tb_environment_resources er
WHERE er.environment_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1
      FROM tb_resources r
      WHERE r.workspace_id = er.workspace_id
        AND LOWER(TRIM(r.name)) = LOWER(TRIM(er.name))
  )
ORDER BY er.workspace_id, LOWER(TRIM(er.name)), er.active DESC, er.updated_at DESC;

-- 5. Adiciona FK resource_id em tb_environment_resources e vincula todas as alocações
ALTER TABLE tb_environment_resources
    ADD COLUMN resource_id UUID;

UPDATE tb_environment_resources er
SET resource_id = (
    SELECT r.id
    FROM tb_resources r
    WHERE r.workspace_id = er.workspace_id
      AND LOWER(TRIM(r.name)) = LOWER(TRIM(er.name))
    ORDER BY r.active DESC, r.updated_at DESC
    LIMIT 1
)
WHERE er.environment_id IS NOT NULL;

-- Remove os antigos registros de catálogo da tabela de alocações (agora residem em tb_resources)
DELETE FROM tb_environment_resources WHERE environment_id IS NULL;

-- Garante quantidade preenchida e aplica constraints normalizadas em tb_environment_resources
UPDATE tb_environment_resources SET quantity = 1 WHERE quantity IS NULL;

ALTER TABLE tb_environment_resources
    ALTER COLUMN environment_id SET NOT NULL,
    ALTER COLUMN resource_id SET NOT NULL,
    ALTER COLUMN quantity SET DEFAULT 1,
    ALTER COLUMN quantity SET NOT NULL,
    ADD CONSTRAINT fk_env_resources_resource FOREIGN KEY (resource_id) REFERENCES tb_resources(id) ON DELETE RESTRICT;

CREATE INDEX idx_env_resources_resource_id ON tb_environment_resources(resource_id);

-- Remove colunas redundantes (name e weight agora vêm exclusivamente de tb_resources via FK)
ALTER TABLE tb_environment_resources
    DROP COLUMN name,
    DROP COLUMN weight;

-- 6. Partial Unique Indexes (WHERE active = TRUE) para suportar Soft Delete + recadastro
ALTER TABLE tb_environments DROP CONSTRAINT IF EXISTS uq_environments_workspace_name;
CREATE UNIQUE INDEX uq_environments_workspace_name_active
    ON tb_environments (workspace_id, LOWER(TRIM(name)))
    WHERE active = TRUE;

ALTER TABLE tb_keys DROP CONSTRAINT IF EXISTS uq_keys_environment_code;
CREATE UNIQUE INDEX uq_keys_environment_code_active
    ON tb_keys (environment_id, LOWER(TRIM(code)))
    WHERE active = TRUE;

ALTER TABLE tb_users DROP CONSTRAINT IF EXISTS uq_users_username;
CREATE UNIQUE INDEX uq_users_username_active
    ON tb_users (username)
    WHERE active = TRUE;

ALTER TABLE tb_users DROP CONSTRAINT IF EXISTS uq_users_email;
CREATE UNIQUE INDEX uq_users_email_active
    ON tb_users (LOWER(TRIM(email)))
    WHERE active = TRUE;

-- 7. Índice composto para buscas de conflito de horário e scheduler de reservas
CREATE INDEX IF NOT EXISTS idx_reservations_conflict_lookup
    ON tb_reservations (workspace_id, environment_id, status, start_time, end_time)
    WHERE active = TRUE;

-- 8. Tabela de tokens de recuperação de senha (Esqueci minha senha)
CREATE TABLE tb_password_reset_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    token VARCHAR(128) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_password_reset_tokens_user FOREIGN KEY (user_id) REFERENCES tb_users(id) ON DELETE CASCADE
);

CREATE INDEX idx_password_reset_tokens_user_id ON tb_password_reset_tokens(user_id);
CREATE INDEX idx_password_reset_tokens_token ON tb_password_reset_tokens(token);

