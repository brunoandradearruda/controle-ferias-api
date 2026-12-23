package br.gov.pb.seplag.controleferias.dto;

import br.gov.pb.seplag.controleferias.domain.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UsuarioCreateRequest(
        @NotBlank(message = "O login (matrícula) é obrigatório.")
        String login,
        @NotBlank(message = "A senha é obrigatória.")
        @Size(min = 6, message = "A senha deve ter no mínimo 6 caracteres.")
        String senha,
        @NotNull(message = "O perfil de acesso é obrigatório.")
        UserRole role
) {}
