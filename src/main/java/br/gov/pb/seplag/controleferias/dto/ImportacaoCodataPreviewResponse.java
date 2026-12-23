package br.gov.pb.seplag.controleferias.dto;

import java.time.LocalDate;
import java.util.List;

public record ImportacaoCodataPreviewResponse(
        Long servidorId,
        String servidorNome,
        String matricula,
        LocalDate dataAdmissaoAtual,
        LocalDate dataPosseDetectada,
        int totalRegistrosDetectados,
        int totalNovos,
        int totalDuplicados,
        List<ItemFeriasCodataDTO> itens,
        List<String> avisos
) {
    public record ItemFeriasCodataDTO(
            int anoInicioAquisitivo,
            int anoFimAquisitivo,
            String referencia,
            int dias,
            LocalDate dataInicioGozo,
            LocalDate dataFimGozo,
            LocalDate dataDocumento,
            String modalidade,
            String numeroPbdoc,
            boolean jaExiste,
            String trechoOriginal
    ) {}
}
