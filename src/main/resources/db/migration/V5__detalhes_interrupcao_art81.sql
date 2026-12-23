-- =============================================================================
-- V5: Rastreabilidade completa de interrupção de férias (Art. 81 - LC 58/2003)
-- =============================================================================

ALTER TABLE solicitacao_ferias
    ADD COLUMN IF NOT EXISTS data_interrupcao DATE,
    ADD COLUMN IF NOT EXISTS dias_efetivamente_gozados INTEGER,
    ADD COLUMN IF NOT EXISTS dias_devolvidos INTEGER,
    ADD COLUMN IF NOT EXISTS motivo_interrupcao TEXT,
    ADD COLUMN IF NOT EXISTS pbdoc_interrupcao VARCHAR(100);
