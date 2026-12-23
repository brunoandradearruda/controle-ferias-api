package br.gov.pb.seplag.controleferias.dto;

import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.domain.Usuario;

public record UsuarioResponse(
        Long id,
        String login,
        String nomeServidor,
        String lotacao,
        UserRole role,
        Boolean ativo
) {
    public static UsuarioResponse from(Usuario usuario, Servidor servidor) {
        return new UsuarioResponse(
                usuario.getId(),
                usuario.getLogin(),
                servidor != null ? servidor.getNome() : null,
                servidor != null ? servidor.getLotacao() : null,
                usuario.getRole(),
                !Boolean.FALSE.equals(usuario.getAtivo())
        );
    }
}
