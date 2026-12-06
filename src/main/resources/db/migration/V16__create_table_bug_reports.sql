-- Tabela de reportes de bugs / suporte enviados pelos usuários
CREATE TABLE tb_bug_reports (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL,
    user_id UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    category VARCHAR(50) NOT NULL DEFAULT 'BUG',
    severity VARCHAR(30) NOT NULL DEFAULT 'MEDIUM',
    description TEXT NOT NULL,
    page_url VARCHAR(500),
    status VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    admin_notes TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_bug_reports_workspace FOREIGN KEY (workspace_id) REFERENCES tb_workspaces(id) ON DELETE RESTRICT,
    CONSTRAINT fk_bug_reports_user FOREIGN KEY (user_id) REFERENCES tb_users(id) ON DELETE RESTRICT
);

CREATE INDEX idx_bug_reports_workspace_id ON tb_bug_reports(workspace_id);
CREATE INDEX idx_bug_reports_status ON tb_bug_reports(status);
CREATE INDEX idx_bug_reports_created_at ON tb_bug_reports(created_at DESC);
