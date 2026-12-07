-- Controle físico de chaves (Modo Portaria + QR Code + PIN opcional)

ALTER TABLE tb_workspaces
    ADD COLUMN IF NOT EXISTS key_control_mode VARCHAR(30) NOT NULL DEFAULT 'AUTOMATIC',
    ADD COLUMN IF NOT EXISTS require_pickup_pin BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE tb_reservations
    ADD COLUMN IF NOT EXISTS key_custody_status VARCHAR(30) NOT NULL DEFAULT 'AUTOMATIC',
    ADD COLUMN IF NOT EXISTS pickup_pin VARCHAR(10),
    ADD COLUMN IF NOT EXISTS picked_up_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS picked_up_by_user_id UUID REFERENCES tb_users(id),
    ADD COLUMN IF NOT EXISTS returned_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS returned_by_user_id UUID REFERENCES tb_users(id),
    ADD COLUMN IF NOT EXISTS overdue_notified BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX IF NOT EXISTS idx_reservations_custody_status ON tb_reservations(key_custody_status);
