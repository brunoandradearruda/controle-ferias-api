package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.OcorrenciaPeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.TipoOcorrenciaPeriodo;
import br.gov.pb.seplag.controleferias.repository.OcorrenciaPeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PeriodoAquisitivoServiceTest {

    @Mock
    private PeriodoAquisitivoRepository periodoRepository;

    @Mock
    private OcorrenciaPeriodoAquisitivoRepository ocorrenciaRepository;

    @InjectMocks
    private PeriodoAquisitivoService service;

    @Test
    void deveGerarPeriodoSemErroParaServidorAdmitidoEm29DeFevereiro() {
        Servidor servidor = new Servidor();
        servidor.setId(1L);
        servidor.setDataAdmissao(LocalDate.of(2024, 2, 29));

        when(periodoRepository.save(any(PeriodoAquisitivo.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        PeriodoAquisitivo periodo = service.gerarPeriodoPorAnoReferencia(servidor, 2026);

        assertEquals(LocalDate.of(2025, 2, 28), periodo.getDataInicio());
        assertEquals(LocalDate.of(2026, 2, 27), periodo.getDataFim());
        assertEquals(30, periodo.getSaldoDias());
    }

    @Test
    void deveGerarSaldoDe40DiasParaOperadorRaioXArt80() {
        Servidor servidor = new Servidor();
        servidor.setId(2L);
        servidor.setOperadorRaioX(true);
        servidor.setDataAdmissao(LocalDate.of(2025, 3, 10));

        when(periodoRepository.save(any(PeriodoAquisitivo.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        PeriodoAquisitivo periodo = service.gerarPeriodoPorAnoReferencia(servidor, 2026);
        assertEquals(40, periodo.getSaldoDias());
    }

    @Test
    void deveSuspenderERetomarCicloRecalculandoDataFimComPbdoc() {
        PeriodoAquisitivo periodo = new PeriodoAquisitivo();
        periodo.setId(10L);
        periodo.setDataInicio(LocalDate.of(2025, 1, 1));
        periodo.setDataFim(LocalDate.of(2025, 12, 31));
        periodo.setOcorrencias(new ArrayList<>());

        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodo));
        when(ocorrenciaRepository.save(any(OcorrenciaPeriodoAquisitivo.class))).thenAnswer(inv -> {
            OcorrenciaPeriodoAquisitivo oc = inv.getArgument(0);
            periodo.getOcorrencias().add(oc);
            return oc;
        });

        // Suspende em 01/07/2025 (restavam 183 dias até 31/12/2025)
        service.suspenderCiclo(10L, LocalDate.of(2025, 7, 1), " sep-prc-2025/00100 ", "Licença sem vencimento");

        // Bloqueia segunda suspensão consecutiva
        assertThrows(
                IllegalStateException.class,
                () -> service.suspenderCiclo(10L, LocalDate.of(2025, 8, 1), "SEP-PRC-2025/00101", "Duplicada")
        );

        // Retoma em 01/09/2025 -> nova dataFim = 01/09/2025 + 183 dias = 03/03/2026
        service.retomarCiclo(10L, LocalDate.of(2025, 9, 1), "sep-prc-2025/00200", "Retorno às atividades");

        assertEquals(LocalDate.of(2026, 3, 3), periodo.getDataFim());
        assertEquals(2, periodo.getOcorrencias().size());
        assertEquals(TipoOcorrenciaPeriodo.SUSPENSAO, periodo.getOcorrencias().get(0).getTipo());
        assertEquals("SEP-PRC-2025/00100", periodo.getOcorrencias().get(0).getNumeroPbdoc());
        assertEquals(TipoOcorrenciaPeriodo.RETOMADA, periodo.getOcorrencias().get(1).getTipo());
        assertEquals("SEP-PRC-2025/00200", periodo.getOcorrencias().get(1).getNumeroPbdoc());

        ArgumentCaptor<PeriodoAquisitivo> captor = ArgumentCaptor.forClass(PeriodoAquisitivo.class);
        verify(periodoRepository, atLeastOnce()).save(captor.capture());
        assertEquals(LocalDate.of(2026, 3, 3), captor.getValue().getDataFim());
    }

    @Test
    void deveBloquearSuspensaoSemPbdocOuForaDoIntervalo() {
        PeriodoAquisitivo periodo = new PeriodoAquisitivo();
        periodo.setId(10L);
        periodo.setDataInicio(LocalDate.of(2025, 1, 1));
        periodo.setDataFim(LocalDate.of(2025, 12, 31));
        periodo.setOcorrencias(new ArrayList<>());

        when(periodoRepository.findById(10L)).thenReturn(Optional.of(periodo));

        assertThrows(
                IllegalArgumentException.class,
                () -> service.suspenderCiclo(10L, LocalDate.of(2025, 6, 1), "   ", "Sem processo")
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> service.suspenderCiclo(10L, LocalDate.of(2026, 2, 1), "SEP-PRC-2026/00001", "Fora do período")
        );
    }
}
