-- =============================================================================
-- V8: Adiciona campo de e-mail institucional/contato ao cadastro de servidores
-- =============================================================================

ALTER TABLE servidor
    ADD COLUMN IF NOT EXISTS email VARCHAR(150);
