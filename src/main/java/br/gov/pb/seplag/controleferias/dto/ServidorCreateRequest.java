package br.gov.pb.seplag.controleferias.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record ServidorCreateRequest(
        @NotBlank(message = "A matrícula é obrigatória.")
        @Pattern(regexp = "^\\d{3}\\.\\d{3}-\\d$", message = "Formato de matrícula inválido. Use o padrão 000.000-0.")
        String matricula,

        @NotBlank(message = "O nome completo é obrigatório.")
        @Size(min = 3, max = 150, message = "O nome deve ter entre 3 e 150 caracteres.")
        String nome,

        @Email(message = "Informe um e-mail válido.")
        @Size(max = 150, message = "O e-mail deve ter no máximo 150 caracteres.")
        String email,

        @Size(max = 20, message = "O telefone deve ter no máximo 20 caracteres.")
        String telefone,

        @NotBlank(message = "O cargo é obrigatório.")
        @Size(max = 120, message = "O cargo deve ter no máximo 120 caracteres.")
        String cargo,

        @NotBlank(message = "A lotação é obrigatória.")
        @Size(max = 120, message = "A lotação deve ter no máximo 120 caracteres.")
        String lotacao,

        @NotNull(message = "A data de admissão é obrigatória.")
        @PastOrPresent(message = "A data de admissão não pode ser futura.")
        LocalDate dataAdmissao,

        Boolean operadorRaioX
) {}
