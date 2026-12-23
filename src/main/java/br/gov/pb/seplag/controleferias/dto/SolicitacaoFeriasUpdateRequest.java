package br.gov.pb.seplag.controleferias.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record SolicitacaoFeriasUpdateRequest(
        LocalDate dataInicioGozo,
        @NotNull(message = "Informe a quantidade de dias.")
        @Min(value = 1, message = "A quantidade mínima é 1 dia.")
        @Max(value = 30, message = "A quantidade máxima por solicitação é 30 dias.")
        Integer diasSolicitados,
        Boolean abonoPecuniario,
        @NotBlank(message = "Informe o número do processo PBDOC.")
        @Size(min = 3, max = 120, message = "O número do processo PBDOC deve ter entre 3 e 120 caracteres.")
        String numeroPbdoc,
        @Size(max = 150, message = "O nome do chefe imediato deve ter no máximo 150 caracteres.")
        String chefeImediato
) {}
