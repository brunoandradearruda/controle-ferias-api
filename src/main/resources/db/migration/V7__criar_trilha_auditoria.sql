-- ============================================================================
-- V7: Trilha de Auditoria Imutável (Governança e Controle Interno SEPLAG-PB)
-- ============================================================================

CREATE TABLE IF NOT EXISTS auditoria_evento (
    id BIGSERIAL PRIMARY KEY,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ator_login VARCHAR(100) NOT NULL,
    ator_nome VARCHAR(255),
    ator_role VARCHAR(30),
    modulo VARCHAR(40) NOT NULL,
    acao VARCHAR(60) NOT NULL,
    entidade VARCHAR(60) NOT NULL,
    entidade_id BIGINT,
    resumo VARCHAR(500) NOT NULL,
    detalhes TEXT
);

CREATE INDEX IF NOT EXISTS idx_auditoria_criado_em ON auditoria_evento (criado_em DESC);
CREATE INDEX IF NOT EXISTS idx_auditoria_modulo ON auditoria_evento (modulo);
CREATE INDEX IF NOT EXISTS idx_auditoria_ator ON auditoria_evento (ator_login);
CREATE INDEX IF NOT EXISTS idx_auditoria_acao ON auditoria_evento (acao);
