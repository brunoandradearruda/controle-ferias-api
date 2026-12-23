package br.gov.pb.seplag.controleferias.repository;

import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.domain.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    // O Spring Security vai usar isso na hora de validar o usuário e senha
    UserDetails findByLogin(String login);

    Optional<Usuario> findFirstByLogin(String login);

    boolean existsByLogin(String login);

    long countByRoleAndAtivoTrue(UserRole role);
}