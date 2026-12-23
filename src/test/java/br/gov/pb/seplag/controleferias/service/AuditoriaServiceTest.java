package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.AuditoriaEvento;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.domain.Usuario;
import br.gov.pb.seplag.controleferias.dto.AuditoriaEventoResponse;
import br.gov.pb.seplag.controleferias.repository.AuditoriaEventoRepository;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuditoriaServiceTest {

    @Mock
    private AuditoriaEventoRepository auditoriaRepository;

    @Mock
    private ServidorRepository servidorRepository;

    @InjectMocks
    private AuditoriaService auditoriaService;

    @AfterEach
    void limparContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void deveRegistrarEventoComAtorAutenticadoENomeDoServidor() {
        Usuario admin = new Usuario();
        admin.setLogin("184.351-6");
        admin.setRole(UserRole.ADMIN);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities())
        );

        Servidor srv = new Servidor();
        srv.setMatricula("184.351-6");
        srv.setNome("BRUNO ANDRADE DE ARRUDA");
        when(servidorRepository.findByMatricula("184.351-6")).thenReturn(Optional.of(srv));

        auditoriaService.registrar(
                "FERIAS",
                "APROVAR_SOLICITACAO",
                "SolicitacaoFerias",
                42L,
                "Aprovada solicitação #42",
                "PBDOC SEP-PRC-2026/00100"
        );

        ArgumentCaptor<AuditoriaEvento> captor = ArgumentCaptor.forClass(AuditoriaEvento.class);
        verify(auditoriaRepository).save(captor.capture());

        AuditoriaEvento salvo = captor.getValue();
        assertEquals("184.351-6", salvo.getAtorLogin());
        assertEquals("BRUNO ANDRADE DE ARRUDA", salvo.getAtorNome());
        assertEquals("ADMIN", salvo.getAtorRole());
        assertEquals("FERIAS", salvo.getModulo());
        assertEquals("APROVAR_SOLICITACAO", salvo.getAcao());
        assertEquals(42L, salvo.getEntidadeId());
        assertNotNull(salvo.getCriadoEm());
    }

    @Test
    void deveFiltrarEventosPorModuloAcaoEBusca() {
        AuditoriaEvento e1 = new AuditoriaEvento();
        e1.setId(1L);
        e1.setCriadoEm(LocalDateTime.of(2026, 12, 20, 10, 0));
        e1.setAtorLogin("184.351-6");
        e1.setAtorNome("BRUNO ANDRADE");
        e1.setAtorRole("ADMIN");
        e1.setModulo("FERIAS");
        e1.setAcao("INTERROMPER_ART81");
        e1.setEntidade("SolicitacaoFerias");
        e1.setResumo("Interrupção Art. 81 #10");
        e1.setDetalhes("PBDOC SEP-PRC-2026/00999");

        AuditoriaEvento e2 = new AuditoriaEvento();
        e2.setId(2L);
        e2.setCriadoEm(LocalDateTime.of(2026, 12, 18, 9, 0));
        e2.setAtorLogin("200.100-1");
        e2.setAtorNome("MARIA SILVA");
        e2.setAtorRole("ADMIN");
        e2.setModulo("USUARIO");
        e2.setAcao("RESETAR_SENHA");
        e2.setEntidade("Usuario");
        e2.setResumo("Senha redefinida");

        when(auditoriaRepository.findAllByOrderByCriadoEmDesc(any(Pageable.class)))
                .thenReturn(List.of(e1, e2));

        List<AuditoriaEventoResponse> filtrados = auditoriaService.listarEventos(
                "FERIAS",
                null,
                null,
                LocalDate.of(2026, 12, 19),
                LocalDate.of(2026, 12, 21),
                "00999",
                100
        );

        assertEquals(1, filtrados.size());
        assertEquals("INTERROMPER_ART81", filtrados.get(0).acao());
    }
}
