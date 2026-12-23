package br.gov.pb.seplag.controleferias.dto;

import br.gov.pb.seplag.controleferias.domain.ModalidadeFerias;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record SolicitacaoFeriasRequest(
        ModalidadeFerias modalidade,
        LocalDate dataInicioGozo,
        @NotNull(message = "Informe a quantidade de dias solicitados.")
        @Min(value = 1, message = "A quantidade mínima de dias é 1.")
        @Max(value = 30, message = "A quantidade máxima de dias por solicitação é 30.")
        Integer diasSolicitados,
        Boolean abonoPecuniario,
        String numeroPbdoc,
        @Size(max = 150, message = "O nome do chefe imediato deve ter no máximo 150 caracteres.")
        String chefeImediato,
        Boolean isRetroativo,
        Boolean ignorarOrdemFifo
) {}