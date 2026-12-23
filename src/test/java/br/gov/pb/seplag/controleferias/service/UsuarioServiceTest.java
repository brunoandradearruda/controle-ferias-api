package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.domain.Usuario;
import br.gov.pb.seplag.controleferias.dto.UsuarioCreateRequest;
import br.gov.pb.seplag.controleferias.dto.UsuarioResponse;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UsuarioServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private ServidorRepository servidorRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UsuarioService usuarioService;

    @Test
    void deveCriarUsuarioComSenhaCriptografadaEVinculoDeServidor() {
        Servidor srv = new Servidor();
        srv.setNome("Maria Gestora");
        srv.setMatricula("200.100-1");
        srv.setLotacao("Recursos Humanos (RH)");

        when(usuarioRepository.existsByLogin("200.100-1")).thenReturn(false);
        when(passwordEncoder.encode("senha123")).thenReturn("$bcrypt$hash");
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> {
            Usuario u = inv.getArgument(0);
            u.setId(5L);
            return u;
        });
        when(servidorRepository.findByMatricula("200.100-1")).thenReturn(Optional.of(srv));

        UsuarioResponse resp = usuarioService.criarUsuario(
                new UsuarioCreateRequest(" 200.100-1 ", "senha123", UserRole.CHEFIA)
        );

        assertEquals(5L, resp.id());
        assertEquals("200.100-1", resp.login());
        assertEquals("Maria Gestora", resp.nomeServidor());
        assertEquals(UserRole.CHEFIA, resp.role());
        assertTrue(resp.ativo());
    }

    @Test
    void deveBloquearLoginDuplicadoESenhaCurta() {
        when(usuarioRepository.existsByLogin("184.351-6")).thenReturn(true);

        assertThrows(
                IllegalArgumentException.class,
                () -> usuarioService.criarUsuario(new UsuarioCreateRequest("184.351-6", "123456", UserRole.ADMIN))
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> usuarioService.criarUsuario(new UsuarioCreateRequest("111.222-3", "123", UserRole.SERVIDOR))
        );
    }

    @Test
    void deveImpedirAutoRebaixamentoEAutoDesativacaoDoAdmin() {
        Usuario admin = new Usuario(1L, "184.351-6", "$hash", UserRole.ADMIN, true);
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(admin));

        assertThrows(
                IllegalArgumentException.class,
                () -> usuarioService.atualizarRole(1L, UserRole.CHEFIA, "184.351-6")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> usuarioService.alterarStatus(1L, false, "184.351-6")
        );
    }

    @Test
    void deveImpedirDesativacaoOuRebaixamentoDoUltimoAdminAtivo() {
        Usuario outroAdmin = new Usuario(2L, "999.888-7", "$hash", UserRole.ADMIN, true);
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(outroAdmin));
        when(usuarioRepository.countByRoleAndAtivoTrue(UserRole.ADMIN)).thenReturn(1L);

        assertThrows(
                IllegalArgumentException.class,
                () -> usuarioService.atualizarRole(2L, UserRole.SERVIDOR, "184.351-6")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> usuarioService.alterarStatus(2L, false, "184.351-6")
        );
    }

    @Test
    void deveValidarAlteracaoDaPropriaSenha() {
        Usuario usuario = new Usuario(3L, "200.100-1", "$hashAtual", UserRole.SERVIDOR, true);
        when(usuarioRepository.findFirstByLogin("200.100-1")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("errada", "$hashAtual")).thenReturn(false);
        when(passwordEncoder.matches("atual123", "$hashAtual")).thenReturn(true);
        when(passwordEncoder.matches("nova456", "$hashAtual")).thenReturn(false);
        when(passwordEncoder.encode("nova456")).thenReturn("$hashNova");

        // Senha atual incorreta
        assertThrows(
                IllegalArgumentException.class,
                () -> usuarioService.alterarPropriaSenha("200.100-1", "errada", "nova456")
        );

        // Nova senha igual à atual
        assertThrows(
                IllegalArgumentException.class,
                () -> usuarioService.alterarPropriaSenha("200.100-1", "atual123", "atual123")
        );

        // Alteração válida
        usuarioService.alterarPropriaSenha("200.100-1", "atual123", "nova456");
        assertEquals("$hashNova", usuario.getSenha());
        verify(usuarioRepository).save(usuario);
    }
}
