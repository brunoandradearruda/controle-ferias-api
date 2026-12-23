-- =============================================================================
-- V4: Suporte a anexo PDF de autorização nas solicitações de férias
-- =============================================================================

ALTER TABLE solicitacao_ferias
    ADD COLUMN IF NOT EXISTS anexo_autorizacao_nome VARCHAR(255),
    ADD COLUMN IF NOT EXISTS anexo_autorizacao_tamanho BIGINT;

CREATE TABLE IF NOT EXISTS anexo_solicitacao_ferias (
    id BIGSERIAL PRIMARY KEY,
    solicitacao_ferias_id BIGINT UNIQUE NOT NULL REFERENCES solicitacao_ferias(id) ON DELETE CASCADE,
    nome_arquivo VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL DEFAULT 'application/pdf',
    tamanho_bytes BIGINT NOT NULL,
    conteudo BYTEA NOT NULL,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
