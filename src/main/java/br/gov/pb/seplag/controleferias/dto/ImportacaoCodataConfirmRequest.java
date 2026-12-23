package br.gov.pb.seplag.controleferias.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;

public record ImportacaoCodataConfirmRequest(
        boolean atualizarDataAdmissao,
        LocalDate novaDataAdmissao,
        @NotEmpty(message = "Selecione ao menos um registro de férias para importar.")
        List<@Valid ItemConfirmacaoCodata> itens
) {
    public record ItemConfirmacaoCodata(
            @Min(1980) @Max(2100) int anoInicioAquisitivo,
            @Min(1980) @Max(2100) int anoFimAquisitivo,
            @Min(1) @Max(40) int dias,
            @NotNull(message = "A data de início do gozo é obrigatória.")
            LocalDate dataInicioGozo,
            String modalidade,
            String numeroPbdoc
    ) {}
}
