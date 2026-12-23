-- =============================================================================
-- V6: Rastreabilidade PBDOC e justificativa nos afastamentos legais
-- =============================================================================

ALTER TABLE afastamento
    ADD COLUMN IF NOT EXISTS numero_pbdoc VARCHAR(100),
    ADD COLUMN IF NOT EXISTS justificativa TEXT;
