package br.gov.pb.seplag.controleferias.dto;

public record ImportacaoCodataConfirmResponse(
        int importados,
        int ignoradosDuplicados,
        int periodosCriados,
        boolean dataAdmissaoAtualizada,
        String mensagem
) {}
