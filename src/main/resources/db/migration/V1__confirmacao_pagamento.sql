ALTER TABLE IF EXISTS agendamento_model
    ADD COLUMN IF NOT EXISTS confirmado_em timestamp with time zone;
