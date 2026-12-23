package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.AnexoSolicitacaoFerias;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.repository.AnexoSolicitacaoFeriasRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AnexoAutorizacaoServiceTest {

    @Mock
    private SolicitacaoFeriasRepository solicitacaoRepository;

    @Mock
    private AnexoSolicitacaoFeriasRepository anexoRepository;

    @InjectMocks
    private AnexoAutorizacaoService service;

    @Test
    void deveSalvarAnexoPdfValidoESanitizarNomeDoArquivo() {
        SolicitacaoFerias solicitacao = new SolicitacaoFerias();
        solicitacao.setId(42L);

        byte[] pdfValido = "%PDF-1.7\n1 0 obj\n<<>>\nendobj".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile arquivo = new MockMultipartFile(
                "arquivo",
                "../../pasta/Autorizacao Ferias #1.pdf",
                "application/pdf",
                pdfValido
        );

        when(solicitacaoRepository.findById(42L)).thenReturn(Optional.of(solicitacao));
        when(anexoRepository.findBySolicitacaoFeriasId(42L)).thenReturn(Optional.empty());
        when(anexoRepository.save(any(AnexoSolicitacaoFerias.class))).thenAnswer(inv -> inv.getArgument(0));

        AnexoSolicitacaoFerias salvo = service.salvarAnexoPdf(42L, arquivo);

        assertEquals("Autorizacao Ferias _1.pdf", salvo.getNomeArquivo());
        assertEquals("application/pdf", salvo.getContentType());
        assertEquals((long) pdfValido.length, salvo.getTamanhoBytes());
        assertEquals("Autorizacao Ferias _1.pdf", solicitacao.getAnexoAutorizacaoNome());
        verify(solicitacaoRepository).save(solicitacao);
    }

    @Test
    void deveRejeitarArquivoQueNaoPossuiAssinaturaDePdf() {
        MockMultipartFile falsoPdf = new MockMultipartFile(
                "arquivo",
                "autorizacao.pdf",
                "application/pdf",
                "<html><body>nao sou pdf</body></html>".getBytes(StandardCharsets.UTF_8)
        );

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.salvarAnexoPdf(10L, falsoPdf)
        );
        assertTrue(ex.getMessage().contains("apenas documentos no formato PDF"));
        verifyNoInteractions(anexoRepository);
    }

    @Test
    void deveRejeitarArquivoVazioOuAcimaDe5MB() {
        MockMultipartFile vazio = new MockMultipartFile("arquivo", "vazio.pdf", "application/pdf", new byte[0]);
        assertThrows(IllegalArgumentException.class, () -> service.salvarAnexoPdf(10L, vazio));

        byte[] grande = new byte[(int) AnexoAutorizacaoService.TAMANHO_MAXIMO_BYTES + 1];
        grande[0] = 0x25;
        grande[1] = 0x50;
        grande[2] = 0x44;
        grande[3] = 0x46;
        grande[4] = 0x2D;
        MockMultipartFile maiorQueLimite = new MockMultipartFile("arquivo", "grande.pdf", "application/pdf", grande);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.salvarAnexoPdf(10L, maiorQueLimite)
        );
        assertTrue(ex.getMessage().contains("5 MB"));
    }
}
