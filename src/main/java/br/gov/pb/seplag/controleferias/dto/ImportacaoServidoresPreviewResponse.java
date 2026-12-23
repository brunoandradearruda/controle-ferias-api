package br.gov.pb.seplag.controleferias.dto;

import java.time.LocalDate;
import java.util.List;

public record ImportacaoServidoresPreviewResponse(
        String nomeArquivo,
        int totalLinhasLidas,
        int totalValidas,
        int totalDuplicadas,
        int totalInvalidas,
        int totalNovatos,
        List<String> avisosGerais,
        List<LinhaServidorPreviewDTO> linhas
) {
    public record LinhaServidorPreviewDTO(
            int numeroLinha,
            String matricula,
            String nome,
            String email,
            String telefone,
            String cargo,
            String lotacao,
            LocalDate dataAdmissao,
            boolean operadorRaioX,
            String status,
            boolean novatoAnoAtual,
            List<String> erros,
            List<String> avisos
    ) {}
}
