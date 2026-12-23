-- =============================================================================
-- V10: Adiciona campo de contato telefônico ao cadastro de servidores
-- =============================================================================

ALTER TABLE servidor
    ADD COLUMN IF NOT EXISTS telefone VARCHAR(20);
