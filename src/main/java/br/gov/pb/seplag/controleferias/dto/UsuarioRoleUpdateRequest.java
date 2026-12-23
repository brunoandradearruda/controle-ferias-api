package br.gov.pb.seplag.controleferias.dto;

import br.gov.pb.seplag.controleferias.domain.UserRole;

public record UsuarioRoleUpdateRequest(
        UserRole role
) {}
