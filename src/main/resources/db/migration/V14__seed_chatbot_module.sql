-- Adiciona o módulo padrão de Assistente Virtual / Chatbot (MOD-08)
INSERT INTO tb_modules (slug, name, active)
VALUES ('MOD-08', 'Assistente Virtual (Chatbot)', TRUE)
ON CONFLICT (slug) DO UPDATE
SET name = EXCLUDED.name,
    active = TRUE,
    updated_at = NOW();

-- Vincula automaticamente o MOD-08 aos workspaces já existentes
INSERT INTO tb_workspace_modules (workspace_id, module_id, active)
SELECT w.id, m.id, TRUE
FROM tb_workspaces w
CROSS JOIN tb_modules m
WHERE m.slug = 'MOD-08'
ON CONFLICT (workspace_id, module_id) DO NOTHING;
