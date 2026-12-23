package br.gov.pb.seplag.controleferias.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record ImportacaoServidoresConfirmRequest(
        String nomeArquivo,
        @NotEmpty(message = "Selecione ao menos um servidor válido para importar.")
        List<@Valid ServidorCreateRequest> servidores
) {}
