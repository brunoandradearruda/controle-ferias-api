package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.Afastamento;
import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.TipoAfastamento;
import br.gov.pb.seplag.controleferias.repository.AfastamentoRepository;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServidorServiceTest {

    @Mock
    private ServidorRepository servidorRepository;

    @Mock
    private PeriodoAquisitivoService periodoService;

    @Mock
    private PeriodoAquisitivoRepository periodoAquisitivoRepository;

    @Mock
    private SolicitacaoFeriasRepository solicitacaoFeriasRepository;

    @Mock
    private AfastamentoRepository afastamentoRepository;

    @InjectMocks
    private ServidorService servidorService;

    @Test
    void deveRegistrarAfastamentoComPbdocEProrrogarPeriodoVigente() {
        Servidor servidor = new Servidor();
        servidor.setId(10L);
        servidor.setNome("Servidor Teste");

        PeriodoAquisitivo periodo = new PeriodoAquisitivo();
        periodo.setId(100L);
        periodo.setServidor(servidor);
        periodo.setDataInicio(LocalDate.of(2026, 1, 1));
        periodo.setDataFim(LocalDate.of(2026, 12, 31));

        when(servidorRepository.findById(10L)).thenReturn(Optional.of(servidor));
        when(afastamentoRepository.save(any(Afastamento.class))).thenAnswer(inv -> inv.getArgument(0));
        when(periodoAquisitivoRepository.findByServidorId(10L)).thenReturn(List.of(periodo));

        Afastamento salvo = servidorService.registrarAfastamento(
                10L,
                TipoAfastamento.LICENCA_SEM_VENCIMENTO,
                LocalDate.of(2026, 6, 1),
                LocalDate.of(2026, 6, 10),
                " sep-prc-2026/00450 ",
                "Portaria DOE nº 100"
        );

        assertEquals(10, salvo.getQuantidadeDias());
        assertEquals("SEP-PRC-2026/00450", salvo.getNumeroPbdoc());
        assertEquals("Portaria DOE nº 100", salvo.getJustificativa());
        assertEquals(LocalDate.of(2027, 1, 10), periodo.getDataFim());
        verify(periodoAquisitivoRepository).save(periodo);
    }

    @Test
    void deveBloquearAfastamentoSemPbdocOuComDatasInvertidas() {
        assertThrows(
                IllegalArgumentException.class,
                () -> servidorService.registrarAfastamento(
                        10L,
                        TipoAfastamento.FALTAS_NAO_JUSTIFICADAS,
                        LocalDate.of(2026, 8, 10),
                        LocalDate.of(2026, 8, 1),
                        "SEP-PRC-2026/00100",
                        null
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> servidorService.registrarAfastamento(
                        10L,
                        TipoAfastamento.FALTAS_NAO_JUSTIFICADAS,
                        LocalDate.of(2026, 8, 1),
                        LocalDate.of(2026, 8, 5),
                        "  ",
                        null
                )
        );
    }

    @Test
    void deveRemanejarServidoresEmLoteComSucesso() {
        Servidor s1 = new Servidor();
        s1.setId(1L);
        s1.setLotacao("DIREGE");

        Servidor s2 = new Servidor();
        s2.setId(2L);
        s2.setLotacao("Recursos Humanos (RH)");

        when(servidorRepository.findAllById(List.of(1L, 2L))).thenReturn(List.of(s1, s2));

        int total = servidorService.remanejarEmLote(List.of(1L, 2L), "  Tecnologia da Informação (TI)  ");

        assertEquals(2, total);
        assertEquals("Tecnologia da Informação (TI)", s1.getLotacao());
        assertEquals("Tecnologia da Informação (TI)", s2.getLotacao());
        verify(servidorRepository).saveAll(List.of(s1, s2));
    }

    @Test
    void deveValidarEntradaInvalidaNoRemanejamentoEmLote() {
        assertThrows(
                IllegalArgumentException.class,
                () -> servidorService.remanejarEmLote(List.of(), "DIREGE")
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> servidorService.remanejarEmLote(List.of(1L), "   ")
        );
    }
}
