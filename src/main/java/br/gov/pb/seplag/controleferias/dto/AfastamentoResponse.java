package br.gov.pb.seplag.controleferias.dto;

import br.gov.pb.seplag.controleferias.domain.Afastamento;
import br.gov.pb.seplag.controleferias.domain.TipoAfastamento;

import java.time.LocalDate;

public record AfastamentoResponse(
        Long id,
        TipoAfastamento tipo,
        LocalDate dataInicio,
        LocalDate dataFim,
        Integer quantidadeDias,
        String numeroPbdoc,
        String justificativa
) {
    public AfastamentoResponse(Afastamento afastamento) {
        this(
                afastamento.getId(),
                afastamento.getTipo(),
                afastamento.getDataInicio(),
                afastamento.getDataFim(),
                afastamento.getQuantidadeDias(),
                afastamento.getNumeroPbdoc(),
                afastamento.getJustificativa()
        );
    }
}
