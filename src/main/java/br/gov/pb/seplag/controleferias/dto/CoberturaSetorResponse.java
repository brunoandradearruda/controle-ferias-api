package br.gov.pb.seplag.controleferias.dto;

import java.time.LocalDate;
import java.util.List;

public record CoberturaSetorResponse(
        String setor,
        LocalDate dataInicioAnalisada,
        LocalDate dataFimAnalisada,
        int ativosNoSetor,
        int picoAusentesSimultaneos,
        int minimoPresentes,
        int percentualPicoAusentes,
        int percentualCoberturaMinima,
        LocalDate diaPico,
        String nivelRisco,
        boolean setorSemCobertura,
        boolean anonimizado,
        boolean conflitoProprio,
        List<ColegaSobrepostoDTO> colegasSobrepostos,
        SugestaoJanelaDTO sugestaoJanelaLivre
) {
    public record ColegaSobrepostoDTO(
            String nome,
            String matricula,
            String cargo,
            LocalDate dataInicio,
            LocalDate dataFim,
            String status,
            int diasSobreposicao,
            LocalDate inicioSobreposicao,
            LocalDate fimSobreposicao
    ) {}

    public record SugestaoJanelaDTO(
            LocalDate dataInicio,
            LocalDate dataFim,
            boolean zeroConflitos,
            int picoAusentes,
            String descricao
    ) {}
}
