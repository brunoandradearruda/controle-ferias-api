-- =============================================================================
-- V2: Consolidação do schema completo (idempotente para bases já migradas via Hibernate)
-- =============================================================================

-- 1. Evolução da tabela servidor
ALTER TABLE servidor
    ADD COLUMN IF NOT EXISTS operador_raio_x BOOLEAN DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS ativo BOOLEAN DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS motivo_desligamento VARCHAR(255),
    ADD COLUMN IF NOT EXISTS data_admissao DATE;

UPDATE servidor SET operador_raio_x = FALSE WHERE operador_raio_x IS NULL;
UPDATE servidor SET ativo = TRUE WHERE ativo IS NULL;

-- 2. Evolução da tabela periodo_aquisitivo
ALTER TABLE periodo_aquisitivo
    ADD COLUMN IF NOT EXISTS data_fim_aquisicao DATE;

-- 3. Evolução da tabela solicitacao_ferias
ALTER TABLE solicitacao_ferias
    ADD COLUMN IF NOT EXISTS modalidade VARCHAR(30) NOT NULL DEFAULT 'GOZO',
    ADD COLUMN IF NOT EXISTS numero_pbdoc VARCHAR(100);

-- Férias indenizadas em pecúnia não possuem data de início de gozo
ALTER TABLE solicitacao_ferias
    ALTER COLUMN data_inicio_gozo DROP NOT NULL;

-- Normaliza registros legados criados pela antiga rota duplicada
UPDATE solicitacao_ferias SET status = 'APROVADA' WHERE status = 'APROVADO';
UPDATE solicitacao_ferias SET status = 'REJEITADA' WHERE status = 'REJEITADO';

-- 4. Tabela de usuários (autenticação JWT e RBAC)
CREATE TABLE IF NOT EXISTS usuarios (
    id BIGSERIAL PRIMARY KEY,
    login VARCHAR(100) UNIQUE NOT NULL,
    senha VARCHAR(255) NOT NULL,
    role VARCHAR(30) NOT NULL
);

-- 5. Tabela de afastamentos legais
CREATE TABLE IF NOT EXISTS afastamento (
    id BIGSERIAL PRIMARY KEY,
    servidor_id BIGINT NOT NULL REFERENCES servidor(id),
    tipo VARCHAR(60) NOT NULL,
    data_inicio DATE NOT NULL,
    data_fim DATE NOT NULL,
    quantidade_dias INTEGER NOT NULL
);

-- 6. Tabela de ocorrências de suspensão/retomada de período aquisitivo (vinculadas ao PBDOC)
CREATE TABLE IF NOT EXISTS ocorrencia_periodo_aquisitivo (
    id BIGSERIAL PRIMARY KEY,
    periodo_aquisitivo_id BIGINT NOT NULL REFERENCES periodo_aquisitivo(id),
    tipo VARCHAR(30) NOT NULL,
    data_evento DATE NOT NULL,
    numero_pbdoc VARCHAR(100) NOT NULL,
    justificativa TEXT
);

-- Índices para consultas frequentes do painel, dossiê e motor de cálculo
CREATE INDEX IF NOT EXISTS idx_periodo_servidor ON periodo_aquisitivo (servidor_id);
CREATE INDEX IF NOT EXISTS idx_solicitacao_periodo ON solicitacao_ferias (periodo_aquisitivo_id);
CREATE INDEX IF NOT EXISTS idx_afastamento_servidor ON afastamento (servidor_id);
CREATE INDEX IF NOT EXISTS idx_ocorrencia_periodo ON ocorrencia_periodo_aquisitivo (periodo_aquisitivo_id);
