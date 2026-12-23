package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.domain.Usuario;
import br.gov.pb.seplag.controleferias.dto.AlertaFeriasDTO;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EscopoAcessoServiceTest {

    @Mock
    private ServidorRepository servidorRepository;

    @Mock
    private PeriodoAquisitivoRepository periodoRepository;

    @Mock
    private SolicitacaoFeriasRepository solicitacaoRepository;

    @InjectMocks
    private EscopoAcessoService escopoService;

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
    }

    private void autenticar(String login, UserRole role) {
        Usuario u = new Usuario();
        u.setLogin(login);
        u.setRole(role);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities())
        );
    }

    private Servidor criarServidor(Long id, String mat, String lotacao) {
        Servidor s = new Servidor();
        s.setId(id);
        s.setMatricula(mat);
        s.setNome("Servidor " + id);
        s.setLotacao(lotacao);
        return s;
    }

    @Test
    void servidorComumDeveVerApenasProprioRegistroEBloquearTerceiros() {
        Servidor eu = criarServidor(10L, "111.111-1", "TI");
        Servidor colega = criarServidor(20L, "222.222-2", "TI");

        autenticar("111.111-1", UserRole.SERVIDOR);
        when(servidorRepository.findByMatricula("111.111-1")).thenReturn(Optional.of(eu));
        when(servidorRepository.findById(20L)).thenReturn(Optional.of(colega));

        List<Servidor> filtrados = escopoService.filtrarServidores(List.of(eu, colega));
        assertEquals(1, filtrados.size());
        assertEquals(10L, filtrados.get(0).getId());

        assertDoesNotThrow(() -> escopoService.validarAcessoServidor(eu));
        assertThrows(AccessDeniedException.class, () -> escopoService.validarAcessoServidorPorId(20L));
    }

    @Test
    void chefiaDeveVerApenasPropriaUnidadeEBloquearOutraUnidade() {
        Servidor chefe = criarServidor(1L, "333.333-3", "DIREGE");
        Servidor membroDirege = criarServidor(2L, "444.444-4", "DIREGE");
        Servidor membroTi = criarServidor(3L, "555.555-5", "TI");

        autenticar("333.333-3", UserRole.CHEFIA);
        when(servidorRepository.findByMatricula("333.333-3")).thenReturn(Optional.of(chefe));

        List<Servidor> filtrados = escopoService.filtrarServidores(List.of(chefe, membroDirege, membroTi));
        assertEquals(2, filtrados.size());
        assertTrue(filtrados.stream().allMatch(s -> "DIREGE".equals(s.getLotacao())));

        assertDoesNotThrow(() -> escopoService.validarAcessoServidor(membroDirege));
        assertThrows(AccessDeniedException.class, () -> escopoService.validarAcessoServidor(membroTi));

        AlertaFeriasDTO a1 = new AlertaFeriasDTO("A", "444.444-4", "DIREGE", 2024, 30, LocalDate.now(), "VERMELHO");
        AlertaFeriasDTO a2 = new AlertaFeriasDTO("B", "555.555-5", "TI", 2024, 30, LocalDate.now(), "VERMELHO");
        List<AlertaFeriasDTO> alertas = escopoService.filtrarAlertas(List.of(a1, a2));
        assertEquals(1, alertas.size());
        assertEquals("DIREGE", alertas.get(0).lotacao());
    }

    @Test
    void adminDeveAcessarTodasAsUnidades() {
        Servidor s1 = criarServidor(1L, "184.351-6", "DIREGE");
        Servidor s2 = criarServidor(2L, "555.555-5", "TI");

        autenticar("184.351-6", UserRole.ADMIN);
        when(servidorRepository.findByMatricula("184.351-6")).thenReturn(Optional.of(s1));

        List<Servidor> filtrados = escopoService.filtrarServidores(List.of(s1, s2));
        assertEquals(2, filtrados.size());
        assertDoesNotThrow(() -> escopoService.validarAcessoServidor(s2));
    }
}
