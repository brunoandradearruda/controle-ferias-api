package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.ModalidadeFerias;
import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.dto.AlertaFeriasDTO;
import br.gov.pb.seplag.controleferias.dto.SolicitacaoFeriasUpdateRequest;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FeriasServiceTest {

    @Mock
    private PeriodoAquisitivoRepository periodoRepository;

    @Mock
    private SolicitacaoFeriasRepository solicitacaoRepository;

    @InjectMocks
    private FeriasService feriasService;

    private Servidor servidorAtivo;
    private PeriodoAquisitivo periodoDisponivel;

    @BeforeEach
    void setUp() {
        servidorAtivo = new Servidor();
        servidorAtivo.setId(1L);
        servidorAtivo.setNome("Servidor Teste");
        servidorAtivo.setMatricula("123.456-7");
        servidorAtivo.setLotacao("TI");
        servidorAtivo.setAtivo(true);
        servidorAtivo.setOperadorRaioX(false);
        servidorAtivo.setDataAdmissao(LocalDate.now().minusYears(2));

        periodoDisponivel = new PeriodoAquisitivo();
        periodoDisponivel.setId(10L);
        periodoDisponivel.setServidor(servidorAtivo);
        periodoDisponivel.setAnoReferencia(LocalDate.now().getYear());
        periodoDisponivel.setDataInicio(LocalDate.now().minusMonths(15));
        periodoDisponivel.setDataFim(LocalDate.now().minusMonths(3));
        periodoDisponivel.setSaldoDias(30);
    }

    @Test
    void deveBloquearQuandoExistePeriodoMaisAntigoComSaldoFifo() {
        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodoDisponivel));
        when(periodoRepository.existsPeriodoMaisAntigoComSaldo(1L, periodoDisponivel.getAnoReferencia()))
                .thenReturn(true);

        SolicitacaoFerias req = criarSolicitacaoGozo(LocalDate.now().plusDays(10), 15);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> feriasService.solicitarFracionamento(10L, req, false)
        );
        assertTrue(ex.getMessage().contains("período aquisitivo mais antigo"));
    }

    @Test
    void devePermitirAgendamentoForaDaOrdemFifoQuandoAutorizadoOuRetroativo() {
        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodoDisponivel));
        when(periodoRepository.existsPeriodoMaisAntigoComSaldo(1L, periodoDisponivel.getAnoReferencia()))
                .thenReturn(true);
        when(solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(eq(1L), anyList()))
                .thenReturn(List.of());
        when(solicitacaoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // 1. Agendamento ordinário com liberação excepcional FIFO autorizada
        SolicitacaoFerias reqAtual = criarSolicitacaoGozo(LocalDate.now().plusDays(10), 15);
        SolicitacaoFerias salvaAtual = feriasService.solicitarFracionamento(10L, reqAtual, false, true);
        assertEquals("PENDENTE_CHEFIA", salvaAtual.getStatus());
        assertEquals(15, periodoDisponivel.getSaldoDias());

        // 2. Registro histórico posterior também pode ser lançado fora da ordem FIFO
        SolicitacaoFerias reqRetro = criarSolicitacaoGozo(LocalDate.now().minusDays(20), 15);
        SolicitacaoFerias salvaRetro = feriasService.solicitarFracionamento(10L, reqRetro, true, false);
        assertEquals("APROVADA", salvaRetro.getStatus());
        assertEquals(0, periodoDisponivel.getSaldoDias());
    }

    @Test
    void deveBloquearServidorInativoNoModoOrdinario() {
        servidorAtivo.setAtivo(false);
        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodoDisponivel));

        SolicitacaoFerias req = criarSolicitacaoGozo(LocalDate.now().plusDays(10), 15);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> feriasService.solicitarFracionamento(10L, req, false)
        );
        assertTrue(ex.getMessage().contains("desligado/inativo"));
    }

    @Test
    void deveBloquearLimiteArt79Apos24MesesNoModoOrdinarioEMasLiberarNoRetroativo() {
        periodoDisponivel.setDataInicio(LocalDate.now().minusYears(4));
        periodoDisponivel.setDataFim(LocalDate.now().minusYears(3));
        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodoDisponivel));
        when(periodoRepository.existsPeriodoMaisAntigoComSaldo(anyLong(), anyInt())).thenReturn(false);

        SolicitacaoFerias reqOrdinaria = criarSolicitacaoGozo(LocalDate.now().plusDays(5), 15);
        assertThrows(
                IllegalArgumentException.class,
                () -> feriasService.solicitarFracionamento(10L, reqOrdinaria, false)
        );

        when(solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(eq(1L), anyList()))
                .thenReturn(List.of());
        when(solicitacaoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SolicitacaoFerias reqRetroativa = criarSolicitacaoGozo(LocalDate.now().minusMonths(6), 15);
        SolicitacaoFerias salva = feriasService.solicitarFracionamento(10L, reqRetroativa, true);

        assertEquals("APROVADA", salva.getStatus());
        assertEquals(15, periodoDisponivel.getSaldoDias());
    }

    @Test
    void deveExigirExatamente20DiasParaOperadorRaioXArt80() {
        servidorAtivo.setOperadorRaioX(true);
        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodoDisponivel));
        when(periodoRepository.existsPeriodoMaisAntigoComSaldo(anyLong(), anyInt())).thenReturn(false);
        when(solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(eq(1L), anyList()))
                .thenReturn(List.of());

        SolicitacaoFerias req = criarSolicitacaoGozo(LocalDate.now().plusDays(10), 15);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> feriasService.solicitarFracionamento(10L, req, false)
        );
        assertTrue(ex.getMessage().contains("20 dias"));

        // Também deve bloquear abono pecuniário para operador de Raios X mesmo com 20 dias
        SolicitacaoFerias reqAbono = criarSolicitacaoGozo(LocalDate.now().plusDays(10), 20);
        reqAbono.setAbonoPecuniario(true);
        IllegalArgumentException exAbono = assertThrows(
                IllegalArgumentException.class,
                () -> feriasService.solicitarFracionamento(10L, reqAbono, false)
        );
        assertTrue(exAbono.getMessage().contains("abono pecuniário"));
    }

    @Test
    void deveManterAbonoPecuniarioEmGozoEForcarFalseEmIndenizacao() {
        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodoDisponivel));
        when(periodoRepository.existsPeriodoMaisAntigoComSaldo(anyLong(), anyInt())).thenReturn(false);
        when(solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(eq(1L), anyList()))
                .thenReturn(List.of());
        when(solicitacaoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SolicitacaoFerias reqGozo = criarSolicitacaoGozo(LocalDate.now().plusDays(10), 15);
        reqGozo.setAbonoPecuniario(true);
        SolicitacaoFerias salvaGozo = feriasService.solicitarFracionamento(10L, reqGozo, false);
        assertTrue(Boolean.TRUE.equals(salvaGozo.getAbonoPecuniario()));

        SolicitacaoFerias reqIndenizacao = new SolicitacaoFerias();
        reqIndenizacao.setModalidade(ModalidadeFerias.INDENIZACAO);
        reqIndenizacao.setDiasSolicitados(15);
        reqIndenizacao.setAbonoPecuniario(true);
        reqIndenizacao.setNumeroPbdoc("SEP-PRC-2026/00002");

        SolicitacaoFerias salvaIndenizacao = feriasService.solicitarFracionamento(10L, reqIndenizacao, false);
        assertFalse(Boolean.TRUE.equals(salvaIndenizacao.getAbonoPecuniario()));
    }

    @Test
    void deveEditarSolicitacaoPendenteRecalculandoSaldoEIgnorandoProprioChoque() {
        periodoDisponivel.setSaldoDias(15); // 15 já reservados na solicitação pendente

        SolicitacaoFerias pendente = new SolicitacaoFerias();
        pendente.setId(50L);
        pendente.setPeriodoAquisitivo(periodoDisponivel);
        pendente.setModalidade(ModalidadeFerias.GOZO);
        pendente.setDataInicioGozo(LocalDate.now().plusDays(15));
        pendente.setDiasSolicitados(15);
        pendente.setAbonoPecuniario(false);
        pendente.setNumeroPbdoc("SEP-REQ-2026/00010");
        pendente.setStatus("PENDENTE_CHEFIA");

        when(solicitacaoRepository.findById(50L)).thenReturn(Optional.of(pendente));
        when(solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(eq(1L), anyList()))
                .thenReturn(List.of(pendente));
        when(solicitacaoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var reqEdit = new SolicitacaoFeriasUpdateRequest(
                LocalDate.now().plusDays(20),
                20,
                true,
                "sep-req-2026/00099",
                "  carlos alberto silva  "
        );

        SolicitacaoFerias editada = feriasService.editarPendente(50L, reqEdit);

        assertEquals(20, editada.getDiasSolicitados());
        assertEquals("SEP-REQ-2026/00099", editada.getNumeroPbdoc());
        assertEquals("CARLOS ALBERTO SILVA", editada.getChefeImediato());
        assertTrue(Boolean.TRUE.equals(editada.getAbonoPecuniario()));
        assertEquals(10, periodoDisponivel.getSaldoDias()); // 15 + 15 - 20 = 10
    }

    @Test
    void deveBloquearEdicaoDeSolicitacaoJaAprovadaOuComSaldoInsuficiente() {
        periodoDisponivel.setSaldoDias(5);

        SolicitacaoFerias aprovada = new SolicitacaoFerias();
        aprovada.setId(51L);
        aprovada.setPeriodoAquisitivo(periodoDisponivel);
        aprovada.setStatus("APROVADA");
        when(solicitacaoRepository.findById(51L)).thenReturn(Optional.of(aprovada));

        var req = new SolicitacaoFeriasUpdateRequest(LocalDate.now().plusDays(10), 10, false, "SEP-REQ-2026/1", null);
        assertThrows(IllegalArgumentException.class, () -> feriasService.editarPendente(51L, req));

        SolicitacaoFerias pendente = new SolicitacaoFerias();
        pendente.setId(52L);
        pendente.setPeriodoAquisitivo(periodoDisponivel);
        pendente.setModalidade(ModalidadeFerias.GOZO);
        pendente.setDataInicioGozo(LocalDate.now().plusDays(10));
        pendente.setDiasSolicitados(10); // máximo disponível = 5 + 10 = 15
        pendente.setStatus("PENDENTE_CHEFIA");
        when(solicitacaoRepository.findById(52L)).thenReturn(Optional.of(pendente));
        when(solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(eq(1L), anyList()))
                .thenReturn(List.of(pendente));

        var reqExcesso = new SolicitacaoFeriasUpdateRequest(LocalDate.now().plusDays(12), 20, false, "SEP-REQ-2026/2", null);
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> feriasService.editarPendente(52L, reqExcesso)
        );
        assertTrue(ex.getMessage().contains("Saldo insuficiente"));
    }

    @Test
    void deveBloquearChoqueDeDatasNoGozo() {
        SolicitacaoFerias existente = criarSolicitacaoGozo(LocalDate.now().plusDays(10), 10);
        existente.setStatus("APROVADA");

        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodoDisponivel));
        when(periodoRepository.existsPeriodoMaisAntigoComSaldo(anyLong(), anyInt())).thenReturn(false);
        when(solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(eq(1L), anyList()))
                .thenReturn(List.of(existente));

        SolicitacaoFerias sobreposta = criarSolicitacaoGozo(LocalDate.now().plusDays(15), 5);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> feriasService.solicitarFracionamento(10L, sobreposta, false)
        );
        assertTrue(ex.getMessage().contains("Choque de datas"));
    }

    @Test
    void deveNormalizarPbdocEDebitarSaldoAoSolicitarGozo() {
        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodoDisponivel));
        when(periodoRepository.existsPeriodoMaisAntigoComSaldo(anyLong(), anyInt())).thenReturn(false);
        when(solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(eq(1L), anyList()))
                .thenReturn(List.of());
        when(solicitacaoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SolicitacaoFerias req = criarSolicitacaoGozo(LocalDate.now().plusDays(10), 10);
        req.setNumeroPbdoc("  sep-prc-2026/00099  ");

        SolicitacaoFerias salva = feriasService.solicitarFracionamento(10L, req, false);

        assertEquals("PENDENTE_CHEFIA", salva.getStatus());
        assertEquals("SEP-PRC-2026/00099", salva.getNumeroPbdoc());
        assertEquals(20, periodoDisponivel.getSaldoDias());
    }

    @Test
    void deveDevolverSaldoNaRejeicaoEBloquearDuplaRejeicao() {
        periodoDisponivel.setSaldoDias(20);
        SolicitacaoFerias pendente = criarSolicitacaoGozo(LocalDate.now().plusDays(10), 10);
        pendente.setId(50L);
        pendente.setStatus("PENDENTE_CHEFIA");
        pendente.setPeriodoAquisitivo(periodoDisponivel);

        when(solicitacaoRepository.findById(50L)).thenReturn(Optional.of(pendente));

        feriasService.rejeitar(50L);
        assertEquals("REJEITADA", pendente.getStatus());
        assertEquals(30, periodoDisponivel.getSaldoDias());

        // Segunda chamada não pode somar saldo novamente
        assertThrows(IllegalArgumentException.class, () -> feriasService.rejeitar(50L));
        assertEquals(30, periodoDisponivel.getSaldoDias());
    }

    @Test
    void deveAprovarSolicitacoesPendentesEmLoteEBloquearNaoPendentes() {
        SolicitacaoFerias p1 = criarSolicitacaoGozo(LocalDate.now().plusDays(15), 15);
        p1.setId(101L);
        p1.setStatus("PENDENTE_CHEFIA");

        SolicitacaoFerias p2 = criarSolicitacaoGozo(LocalDate.now().plusDays(30), 15);
        p2.setId(102L);
        p2.setStatus("PENDENTE");

        when(solicitacaoRepository.findAllById(List.of(101L, 102L))).thenReturn(List.of(p1, p2));

        int total = feriasService.aprovarEmLote(List.of(101L, 102L));

        assertEquals(2, total);
        assertEquals("APROVADA", p1.getStatus());
        assertEquals("APROVADA", p2.getStatus());
        verify(solicitacaoRepository).saveAll(List.of(p1, p2));

        // Se alguma não estiver pendente, bloqueia toda a operação
        SolicitacaoFerias jaAprovada = criarSolicitacaoGozo(LocalDate.now().plusDays(40), 10);
        jaAprovada.setId(103L);
        jaAprovada.setStatus("APROVADA");
        when(solicitacaoRepository.findAllById(List.of(103L))).thenReturn(List.of(jaAprovada));

        assertThrows(IllegalArgumentException.class, () -> feriasService.aprovarEmLote(List.of(103L)));
    }

    @Test
    void deveInterromperFeriasNoMeioEDevolverApenasDiasNaoGozadosArt81() {
        periodoDisponivel.setSaldoDias(15);
        LocalDate inicio = LocalDate.now().minusDays(4);
        SolicitacaoFerias emGozo = criarSolicitacaoGozo(inicio, 15);
        emGozo.setId(77L);
        emGozo.setStatus("APROVADA");
        emGozo.setPeriodoAquisitivo(periodoDisponivel);

        when(solicitacaoRepository.findById(77L)).thenReturn(Optional.of(emGozo));
        when(solicitacaoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        LocalDate dataCorte = inicio.plusDays(4);
        SolicitacaoFerias resultado = feriasService.interromper(
                77L,
                dataCorte,
                "Convocação do Secretário por necessidade imperiosa do serviço",
                " sep-prc-2026/00888 "
        );

        assertEquals("INTERROMPIDA", resultado.getStatus());
        assertEquals(dataCorte, resultado.getDataInterrupcao());
        assertEquals(4, resultado.getDiasEfetivamenteGozados());
        assertEquals(11, resultado.getDiasDevolvidos());
        assertEquals("Convocação do Secretário por necessidade imperiosa do serviço", resultado.getMotivoInterrupcao());
        assertEquals("SEP-PRC-2026/00888", resultado.getPbdocInterrupcao());
        // 4 dias usados, 11 dias devolvidos -> 15 + 11 = 26
        assertEquals(26, periodoDisponivel.getSaldoDias());
    }

    @Test
    void deveClassificarRiscoArt79CorretamenteCom24MesesE23MesesEIgnorarInativos() {
        PeriodoAquisitivo vencido = new PeriodoAquisitivo();
        vencido.setServidor(servidorAtivo);
        vencido.setAnoReferencia(2023);
        vencido.setDataFim(LocalDate.now().minusMonths(25));
        vencido.setSaldoDias(30);

        PeriodoAquisitivo vigesimoTerceiroMes = new PeriodoAquisitivo();
        vigesimoTerceiroMes.setServidor(servidorAtivo);
        vigesimoTerceiroMes.setAnoReferencia(2024);
        vigesimoTerceiroMes.setDataFim(LocalDate.now().minusMonths(23).minusDays(5));
        vigesimoTerceiroMes.setSaldoDias(15);

        PeriodoAquisitivo regular = new PeriodoAquisitivo();
        regular.setServidor(servidorAtivo);
        regular.setAnoReferencia(2025);
        regular.setDataFim(LocalDate.now().minusMonths(14));
        regular.setSaldoDias(30);

        Servidor servidorInativo = new Servidor();
        servidorInativo.setId(2L);
        servidorInativo.setNome("Desligado");
        servidorInativo.setAtivo(false);

        PeriodoAquisitivo deInativo = new PeriodoAquisitivo();
        deInativo.setServidor(servidorInativo);
        deInativo.setAnoReferencia(2022);
        deInativo.setDataFim(LocalDate.now().minusMonths(30));
        deInativo.setSaldoDias(30);

        when(periodoRepository.findPeriodosComSaldoPendentes())
                .thenReturn(List.of(vigesimoTerceiroMes, regular, deInativo, vencido));

        List<AlertaFeriasDTO> alertas = feriasService.gerarRelatorioDeRisco();

        assertEquals(2, alertas.size());
        assertEquals("VERMELHO", alertas.get(0).nivelRisco());
        assertEquals(2023, alertas.get(0).anoReferencia());
        assertEquals("AMARELO", alertas.get(1).nivelRisco());
        assertEquals(2024, alertas.get(1).anoReferencia());
    }

    private SolicitacaoFerias criarSolicitacaoGozo(LocalDate inicio, int dias) {
        SolicitacaoFerias s = new SolicitacaoFerias();
        s.setModalidade(ModalidadeFerias.GOZO);
        s.setDataInicioGozo(inicio);
        s.setDiasSolicitados(dias);
        s.setNumeroPbdoc("SEP-PRC-2026/00001");
        s.setAbonoPecuniario(false);
        return s;
    }
}
