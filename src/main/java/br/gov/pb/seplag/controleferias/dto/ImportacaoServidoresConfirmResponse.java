package br.gov.pb.seplag.controleferias.dto;

import java.util.List;

public record ImportacaoServidoresConfirmResponse(
        int totalRecebidos,
        int totalCriados,
        int totalIgnorados,
        int totalComPeriodoInicial,
        List<ServidorImportadoResumo> servidoresCriados,
        List<String> detalhesIgnorados
) {
    public record ServidorImportadoResumo(
            Long id,
            String matricula,
            String nome,
            String lotacao,
            boolean periodoInicialGerado
    ) {}
}
