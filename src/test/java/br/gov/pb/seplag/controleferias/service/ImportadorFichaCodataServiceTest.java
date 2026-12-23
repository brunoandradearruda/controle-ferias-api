package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.dto.ImportacaoCodataConfirmRequest;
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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ImportadorFichaCodataServiceTest {

    @Mock
    private ServidorRepository servidorRepository;

    @Mock
    private PeriodoAquisitivoRepository periodoRepository;

    @Mock
    private SolicitacaoFeriasRepository solicitacaoRepository;

    @Mock
    private AuditoriaService auditoriaService;

    @InjectMocks
    private ImportadorFichaCodataService service;

    private static final String TEXTO_FICHA_CODATA_EXEMPLO = """
            Historico Funcional (Diretas)
            Natureza do Histórico Descrição Data do Documento
            DESIGNACAO PARA EXERCER A FUNCAO DE FISCAL SUBSTITUTO DO CONTRATO 0022/2026 22/07/2026
            GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2025/2026, DE 30 DIAS, DE 23/02/2026 A 24/03/2026. 06/02/2026
            GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2024/2025, DE 30 DIAS, DE 03/02/2025 A 04/03/2025. 07/02/2025
            GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2023/2024, DE 30 DIAS, DE 05/02/2024 A 05/03/2024. 07/02/2024
            GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2022/2023, DE 30 DIAS, DE 06/02/2023 A 07/03/2023. 08/02/2023
            GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2021/2022, DE 30 DIAS, DE 01/03/2022 A 30/03/2022. 08/03/2022
            GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2020/2021, DE 30 DIAS, DE 01/03/2021 A 30/03/2021. 03/03/2021
            NOMEACAO PARA OCUPAR,EM COMISSAO,O CARGO DE ASSESSOR DE GABINETE. POSSE EM 17/02/2021. 16/02/2021
            GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2019/2020, DE 30 DIAS, DE 10/02/2020 A 10/03/2020. 10/02/2020
            GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2018/2019, DE 30 DIAS, DE 04/02/2019 A 05/03/2019. 08/02/2019
            NOMEACAO PARA OCUPAR,EM COMISSAO,O CARGO DE ASSESSOR DE GABINETE. POSSE EM 04/01/2019. 03/01/2019
            GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2017/2018, DE 30 DIAS, DE 15/02/2018 A 16/03/2018. 09/02/2018
            NOMEACAO PARA OCUPAR,EM COMISSAO,O CARGO DE ASSESSOR DE GABINETE. POSSE EM 02/02/2017. 01/02/2017
            """;

    @Test
    void deveExtrairTodasAs9FeriasEPosseInicialDaFichaCodata() {
        var resultado = service.interpretarTextoCodata(TEXTO_FICHA_CODATA_EXEMPLO);

        assertEquals(LocalDate.of(2017, 2, 2), resultado.dataPosseDetectada());
        assertEquals(9, resultado.itens().size());

        // Ordenados cronologicamente do mais antigo ao mais recente
        var primeiro = resultado.itens().getFirst();
        assertEquals(2017, primeiro.anoInicioAquisitivo());
        assertEquals(2018, primeiro.anoFimAquisitivo());
        assertEquals(30, primeiro.dias());
        assertEquals(LocalDate.of(2018, 2, 15), primeiro.dataInicioGozo());
        assertEquals(LocalDate.of(2018, 3, 16), primeiro.dataFimGozo());
        assertEquals("CODATA-HIST", primeiro.numeroPbdoc());

        var ultimo = resultado.itens().getLast();
        assertEquals(2025, ultimo.anoInicioAquisitivo());
        assertEquals(2026, ultimo.anoFimAquisitivo());
        assertEquals(LocalDate.of(2026, 2, 23), ultimo.dataInicioGozo());
        assertEquals(LocalDate.of(2026, 3, 24), ultimo.dataFimGozo());
    }

    @Test
    void deveConfirmarImportacaoCriandoPeriodosEIgnorandoDuplicados() {
        Servidor servidor = new Servidor();
        servidor.setId(1L);
        servidor.setNome("BRUNO ANDRADE DE ARRUDA");
        servidor.setMatricula("184.351-6");
        servidor.setDataAdmissao(LocalDate.of(2017, 1, 1));
        servidor.setOperadorRaioX(false);

        SolicitacaoFerias jaRegistrada = new SolicitacaoFerias();
        jaRegistrada.setDataInicioGozo(LocalDate.of(2018, 2, 15));
        jaRegistrada.setDiasSolicitados(30);
        jaRegistrada.setStatus("APROVADA");

        when(servidorRepository.findById(1L)).thenReturn(Optional.of(servidor));
        when(periodoRepository.findByServidorId(1L)).thenReturn(List.of());
        when(solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(eq(1L), anyList()))
                .thenReturn(List.of(jaRegistrada));
        when(periodoRepository.save(any(PeriodoAquisitivo.class))).thenAnswer(inv -> inv.getArgument(0));
        when(solicitacaoRepository.save(any(SolicitacaoFerias.class))).thenAnswer(inv -> inv.getArgument(0));

        var request = new ImportacaoCodataConfirmRequest(
                true,
                LocalDate.of(2017, 2, 2),
                List.of(
                        new ImportacaoCodataConfirmRequest.ItemConfirmacaoCodata(
                                2017, 2018, 30, LocalDate.of(2018, 2, 15), "GOZO", "CODATA-HIST"
                        ),
                        new ImportacaoCodataConfirmRequest.ItemConfirmacaoCodata(
                                2018, 2019, 30, LocalDate.of(2019, 2, 4), "GOZO", "CODATA-HIST"
                        )
                )
        );

        var resposta = service.confirmarImportacao(1L, request);

        assertEquals(1, resposta.importados());
        assertEquals(1, resposta.ignoradosDuplicados());
        assertTrue(resposta.dataAdmissaoAtualizada());
        assertEquals(LocalDate.of(2017, 2, 2), servidor.getDataAdmissao());
        verify(auditoriaService, times(1)).registrar(
                eq("SERVIDOR"),
                eq("IMPORTAR_FICHA_CODATA"),
                eq("Servidor"),
                eq(1L),
                anyString(),
                anyString()
        );
    }
}
