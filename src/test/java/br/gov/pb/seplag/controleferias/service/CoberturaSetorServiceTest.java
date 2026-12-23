package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.ModalidadeFerias;
import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.dto.CoberturaSetorResponse;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CoberturaSetorServiceTest {

    @Mock
    private ServidorRepository servidorRepository;

    @Mock
    private SolicitacaoFeriasRepository solicitacaoRepository;

    @Mock
    private EscopoAcessoService escopoAcessoService;

    @InjectMocks
    private CoberturaSetorService coberturaSetorService;

    private Servidor criarServidor(Long id, String nome, String matricula, String lotacao) {
        Servidor s = new Servidor();
        s.setId(id);
        s.setNome(nome);
        s.setMatricula(matricula);
        s.setCargo("ANALISTA");
        s.setLotacao(lotacao);
        s.setAtivo(true);
        return s;
    }

    private SolicitacaoFerias criarSolicitacao(Long id, Servidor servidor, LocalDate inicio, int dias, String status) {
        PeriodoAquisitivo pa = new PeriodoAquisitivo();
        pa.setId(id * 10);
        pa.setServidor(servidor);

        SolicitacaoFerias sol = new SolicitacaoFerias();
        sol.setId(id);
        sol.setPeriodoAquisitivo(pa);
        sol.setModalidade(ModalidadeFerias.GOZO);
        sol.setDataInicioGozo(inicio);
        sol.setDiasSolicitados(dias);
        sol.setStatus(status);
        return sol;
    }

    @Test
    void deveCalcularPicoSimultaneoDiaADiaSemDuplaContagem() {
        Servidor alvo = criarServidor(1L, "SERVIDOR ALVO", "100.001-1", "CGGP");
        Servidor colA = criarServidor(2L, "COLEGA A", "100.002-2", "CGGP");
        Servidor colB = criarServidor(3L, "COLEGA B", "100.003-3", "CGGP");
        Servidor colC = criarServidor(4L, "COLEGA C", "100.004-4", "CGGP");
        Servidor colD = criarServidor(5L, "COLEGA D", "100.005-5", "CGGP");

        // Colega A sai de 01/07 a 10/07; Colega B sai de 20/07 a 29/07 (não se sobrepõem entre si!)
        SolicitacaoFerias solA = criarSolicitacao(10L, colA, LocalDate.of(2027, 7, 1), 10, "APROVADA");
        SolicitacaoFerias solB = criarSolicitacao(11L, colB, LocalDate.of(2027, 7, 20), 10, "PENDENTE");

        when(servidorRepository.findById(1L)).thenReturn(Optional.of(alvo));
        when(escopoAcessoService.obterContextoAtual()).thenReturn(Optional.of(
                new EscopoAcessoService.ContextoUsuario("admin", UserRole.ADMIN, null, null, "admin")
        ));
        when(servidorRepository.findAll()).thenReturn(List.of(alvo, colA, colB, colC, colD));
        when(solicitacaoRepository.findAll()).thenReturn(List.of(solA, solB));

        CoberturaSetorResponse res = coberturaSetorService.simularCobertura(
                1L, LocalDate.of(2027, 7, 1), 30, null, null
        );

        assertEquals(5, res.ativosNoSetor());
        assertEquals(2, res.colegasSobrepostos().size());
        // Pico simultâneo real é 2 (alvo + 1 colega por vez), NÃO 3!
        assertEquals(2, res.picoAusentesSimultaneos());
        assertEquals(3, res.minimoPresentes());
        assertEquals(40, res.percentualPicoAusentes());
        assertEquals(60, res.percentualCoberturaMinima());
        assertEquals("CRITICO", res.nivelRisco());
        assertFalse(res.setorSemCobertura());
        assertFalse(res.anonimizado());
        assertEquals("COLEGA A", res.colegasSobrepostos().get(0).nome());
        assertNotNull(res.sugestaoJanelaLivre());
        assertTrue(res.sugestaoJanelaLivre().zeroConflitos());
        assertFalse(res.sugestaoJanelaLivre().dataInicio().getDayOfWeek() == DayOfWeek.SATURDAY);
        assertFalse(res.sugestaoJanelaLivre().dataInicio().getDayOfWeek() == DayOfWeek.SUNDAY);
        // Sugestão livre deve ser a partir de 30/07/2027 (sexta-feira)
        assertEquals(LocalDate.of(2027, 7, 30), res.sugestaoJanelaLivre().dataInicio());
    }

    @Test
    void deveDetectarSetorSemCoberturaEAnonimizarParaPerfilServidor() {
        Servidor alvo = criarServidor(1L, "SERVIDOR ALVO", "100.001-1", "ASCOM");
        Servidor colega = criarServidor(2L, "COLEGA UNICO", "100.002-2", "ASCOM");

        SolicitacaoFerias solCol = criarSolicitacao(20L, colega, LocalDate.of(2027, 8, 2), 15, "APROVADA");

        when(servidorRepository.findById(1L)).thenReturn(Optional.of(alvo));
        when(escopoAcessoService.obterContextoAtual()).thenReturn(Optional.of(
                new EscopoAcessoService.ContextoUsuario("100.001-1", UserRole.SERVIDOR, 1L, "ASCOM", "SERVIDOR ALVO")
        ));
        when(servidorRepository.findAll()).thenReturn(List.of(alvo, colega));
        when(solicitacaoRepository.findAll()).thenReturn(List.of(solCol));

        CoberturaSetorResponse res = coberturaSetorService.simularCobertura(
                1L, LocalDate.of(2027, 8, 9), 15, null, null
        );

        assertTrue(res.setorSemCobertura());
        assertEquals(0, res.minimoPresentes());
        assertEquals(100, res.percentualPicoAusentes());
        assertEquals("CRITICO", res.nivelRisco());
        assertTrue(res.anonimizado());
        assertEquals("Colega do setor #1", res.colegasSobrepostos().get(0).nome());
        assertNull(res.colegasSobrepostos().get(0).matricula());
        assertEquals(8, res.colegasSobrepostos().get(0).diasSobreposicao());
    }

    @Test
    void deveIgnorarPropriaSolicitacaoNaEdicaoERespeitarFeriasInterrompidas() {
        Servidor alvo = criarServidor(1L, "SERVIDOR ALVO", "100.001-1", "CGTI");
        Servidor colega = criarServidor(2L, "COLEGA INTERROMPIDO", "100.002-2", "CGTI");

        // Solicitação do próprio alvo sendo editada (ID 50)
        SolicitacaoFerias solEditada = criarSolicitacao(50L, alvo, LocalDate.of(2027, 9, 6), 15, "PENDENTE");

        // Colega tinha 30 dias a partir de 01/09, mas foi interrompido em 05/09 (gozou só 01/09 a 04/09)
        SolicitacaoFerias solInterrompida = criarSolicitacao(51L, colega, LocalDate.of(2027, 9, 1), 30, "INTERROMPIDA");
        solInterrompida.setDataInterrupcao(LocalDate.of(2027, 9, 5));

        when(servidorRepository.findById(1L)).thenReturn(Optional.of(alvo));
        when(escopoAcessoService.obterContextoAtual()).thenReturn(Optional.of(
                new EscopoAcessoService.ContextoUsuario("admin", UserRole.ADMIN, null, null, "admin")
        ));
        when(servidorRepository.findAll()).thenReturn(List.of(alvo, colega));
        when(solicitacaoRepository.findAll()).thenReturn(List.of(solEditada, solInterrompida));

        CoberturaSetorResponse res = coberturaSetorService.simularCobertura(
                1L, LocalDate.of(2027, 9, 6), 15, 50L, null
        );

        assertEquals("SEM_CONFLITO", res.nivelRisco());
        assertTrue(res.colegasSobrepostos().isEmpty());
        assertFalse(res.conflitoProprio());
        assertNull(res.sugestaoJanelaLivre());
    }
}
