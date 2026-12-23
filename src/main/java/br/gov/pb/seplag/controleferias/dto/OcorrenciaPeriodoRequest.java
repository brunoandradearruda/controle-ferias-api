package br.gov.pb.seplag.controleferias.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record OcorrenciaPeriodoRequest(
        @NotNull(message = "A data do evento é obrigatória.")
        LocalDate dataEvento,
        @NotBlank(message = "O número do processo PBDOC é obrigatório.")
        String numeroPbdoc,
        String justificativa
) {}