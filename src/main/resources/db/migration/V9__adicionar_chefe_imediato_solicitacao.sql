-- =============================================================================
-- V9: Registra o Chefe Imediato anuente nas solicitações de férias
--     (Portaria SEPLAG nº 052/2022, Art. 4º, §1º e §2º)
-- =============================================================================

ALTER TABLE solicitacao_ferias
    ADD COLUMN IF NOT EXISTS chefe_imediato VARCHAR(150);
