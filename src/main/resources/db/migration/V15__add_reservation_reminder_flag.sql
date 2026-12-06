-- Adiciona flag para controle de envio único do lembrete automático 30 min antes da reserva
ALTER TABLE tb_reservations
ADD COLUMN IF NOT EXISTS reminder_sent BOOLEAN NOT NULL DEFAULT FALSE;

-- Marca reservas já iniciadas ou encerradas como lembrete já processado
UPDATE tb_reservations
SET reminder_sent = TRUE
WHERE status <> 'ACTIVE' OR start_time <= NOW();
