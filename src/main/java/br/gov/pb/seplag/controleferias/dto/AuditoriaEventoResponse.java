package br.gov.pb.seplag.controleferias.dto;

import br.gov.pb.seplag.controleferias.domain.AuditoriaEvento;

import java.time.LocalDateTime;

public record AuditoriaEventoResponse(
        Long id,
        LocalDateTime criadoEm,
        String atorLogin,
        String atorNome,
        String atorRole,
        String modulo,
        String acao,
        String entidade,
        Long entidadeId,
        String resumo,
        String detalhes
) {
    public AuditoriaEventoResponse(AuditoriaEvento e) {
        this(
                e.getId(),
                e.getCriadoEm(),
                e.getAtorLogin(),
                e.getAtorNome(),
                e.getAtorRole(),
                e.getModulo(),
                e.getAcao(),
                e.getEntidade(),
                e.getEntidadeId(),
                e.getResumo(),
                e.getDetalhes()
        );
    }
}
