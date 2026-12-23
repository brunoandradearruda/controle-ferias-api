-- =============================================================================
-- V3: Controle de ativação/desativação de contas na tabela usuarios
-- =============================================================================

ALTER TABLE usuarios
    ADD COLUMN IF NOT EXISTS ativo BOOLEAN NOT NULL DEFAULT TRUE;

UPDATE usuarios SET ativo = TRUE WHERE ativo IS NULL;
