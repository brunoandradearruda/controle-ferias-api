package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresConfirmRequest;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresConfirmResponse;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresPreviewResponse;
import br.gov.pb.seplag.controleferias.dto.ServidorCreateRequest;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ImportacaoServidoresServiceTest {

    @Mock
    private ServidorRepository servidorRepository;

    @Mock
    private ServidorService servidorService;

    @Mock
    private AuditoriaService auditoriaService;

    @InjectMocks
    private ImportacaoServidoresService importacaoService;

    @Test
    void deveGerarEAnalisarPlanilhaModeloXlsxComSucesso() {
        byte[] xlsx = importacaoService.gerarModeloXlsx();
        assertTrue(xlsx.length > 2000);

        when(servidorRepository.findAll()).thenReturn(List.of());

        MockMultipartFile arquivo = new MockMultipartFile(
                "arquivo",
                "Modelo_Importacao_Servidores_SEPLAG.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                xlsx
        );

        ImportacaoServidoresPreviewResponse preview = importacaoService.analisarPlanilha(arquivo);

        assertEquals(2, preview.totalLinhasLidas());
        assertEquals(2, preview.totalValidas());
        assertEquals(0, preview.totalDuplicadas());
        assertEquals(0, preview.totalInvalidas());
        assertEquals("123.456-7", preview.linhas().get(0).matricula());
        assertEquals("Subgerência de Recursos Humanos", preview.linhas().get(0).lotacao());
        assertEquals("maria.santos@seplag.pb.gov.br", preview.linhas().get(0).email());
        assertEquals("(83) 99999-1234", preview.linhas().get(0).telefone());
    }

    @Test
    void deveDetectarDuplicadasBancoPlanilhaEErrosNoCsv() {
        Servidor existente = new Servidor();
        existente.setId(1L);
        existente.setMatricula("111.111-1");
        when(servidorRepository.findAll()).thenReturn(List.of(existente));

        String csv = """
                Matricula;Nome Completo;Email;Telefone;Cargo;Lotacao;Data de Admissao;Raios X
                1111111;SERVIDOR JA NO BANCO;ja@seplag.pb.gov.br;83999990001;ANALISTA;Gerencia de Administracao;10/01/2018;Nao
                2222222;SERVIDOR VALIDO;valido@seplag.pb.gov.br;83988881234;TECNICO;subgerencia de recursos humanos;15/02/2026;Sim
                222.222-2;REPETIDO NA PLANILHA;;;TECNICO;Gerência de Administração;15/02/2026;Não
                999;NO;email-invalido;123;;Gerência de Administração;2099-01-01;Nao
                """;

        MockMultipartFile arquivo = new MockMultipartFile(
                "arquivo",
                "servidores.csv",
                "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)
        );

        ImportacaoServidoresPreviewResponse preview = importacaoService.analisarPlanilha(arquivo);

        assertEquals(4, preview.totalLinhasLidas());
        assertEquals(1, preview.totalValidas());
        assertEquals(2, preview.totalDuplicadas());
        assertEquals(1, preview.totalInvalidas());

        assertEquals("DUPLICADA_BANCO", preview.linhas().get(0).status());
        assertEquals("VALIDA", preview.linhas().get(1).status());
        assertEquals("Subgerência de Recursos Humanos", preview.linhas().get(1).lotacao());
        assertEquals("(83) 98888-1234", preview.linhas().get(1).telefone());
        assertTrue(preview.linhas().get(1).operadorRaioX());
        assertEquals("DUPLICADA_PLANILHA", preview.linhas().get(2).status());
        assertEquals("INVALIDA", preview.linhas().get(3).status());
    }

    @Test
    void deveConfirmarImportacaoIgnorandoMatriculasJaExistentes() {
        when(servidorRepository.existsByMatricula("333.333-3")).thenReturn(false);
        when(servidorRepository.existsByMatricula("444.444-4")).thenReturn(true);
        when(servidorService.cadastrar(any(Servidor.class))).thenAnswer(inv -> {
            Servidor s = inv.getArgument(0);
            s.setId(99L);
            return s;
        });

        int anoAtual = LocalDate.now().getYear();
        var req = new ImportacaoServidoresConfirmRequest(
                "folha_seplag.xlsx",
                List.of(
                        new ServidorCreateRequest("333.333-3", "Ana Costa", "ana@seplag.pb.gov.br", "(83) 99999-3333", "Analista", "Gerência de Administração", LocalDate.of(anoAtual, 1, 10), false),
                        new ServidorCreateRequest("444.444-4", "Pedro Lima", null, null, "Técnico", "Gerência de Administração", LocalDate.of(2020, 5, 1), false)
                )
        );

        ImportacaoServidoresConfirmResponse resp = importacaoService.confirmarImportacao(req);

        assertEquals(2, resp.totalRecebidos());
        assertEquals(1, resp.totalCriados());
        assertEquals(1, resp.totalIgnorados());
        assertEquals(1, resp.totalComPeriodoInicial());
        verify(servidorService, times(1)).cadastrar(any(Servidor.class));
        verify(auditoriaService, times(1)).registrar(eq("SERVIDOR"), eq("IMPORTAR_SERVIDORES_LOTE"), any(), any(), any(), any());
    }
}
