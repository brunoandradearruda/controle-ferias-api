package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.AnexoSolicitacaoFerias;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.repository.AnexoSolicitacaoFeriasRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AnexoAutorizacaoService {

    public static final long TAMANHO_MAXIMO_BYTES = 5L * 1024 * 1024; // 5 MB

    private final SolicitacaoFeriasRepository solicitacaoRepository;
    private final AnexoSolicitacaoFeriasRepository anexoRepository;
    private final AuditoriaService auditoriaService;

    @Transactional
    public AnexoSolicitacaoFerias salvarAnexoPdf(Long solicitacaoId, MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Selecione um arquivo PDF válido para anexar.");
        }

        if (arquivo.getSize() > TAMANHO_MAXIMO_BYTES) {
            throw new IllegalArgumentException("O arquivo PDF excede o limite máximo permitido de 5 MB.");
        }

        byte[] bytes;
        try {
            bytes = arquivo.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Não foi possível ler o arquivo enviado.");
        }

        if (!ehPdfValido(bytes)) {
            throw new IllegalArgumentException("Arquivo inválido: apenas documentos no formato PDF são aceitos.");
        }

        SolicitacaoFerias solicitacao = solicitacaoRepository.findById(solicitacaoId)
                .orElseThrow(() -> new IllegalArgumentException("Solicitação de férias não encontrada."));

        String nomeSanitizado = sanitizarNomeArquivo(arquivo.getOriginalFilename(), solicitacaoId);

        AnexoSolicitacaoFerias anexo = anexoRepository.findBySolicitacaoFeriasId(solicitacaoId)
                .orElseGet(AnexoSolicitacaoFerias::new);

        anexo.setSolicitacaoFerias(solicitacao);
        anexo.setNomeArquivo(nomeSanitizado);
        anexo.setContentType("application/pdf");
        anexo.setTamanhoBytes((long) bytes.length);
        anexo.setConteudo(bytes);
        anexo.setCriadoEm(LocalDateTime.now());

        solicitacao.setAnexoAutorizacaoNome(nomeSanitizado);
        solicitacao.setAnexoAutorizacaoTamanho((long) bytes.length);

        solicitacaoRepository.save(solicitacao);
        AnexoSolicitacaoFerias salvo = anexoRepository.save(anexo);

        if (auditoriaService != null) {
            auditoriaService.registrar(
                    "FERIAS",
                    "ANEXAR_AUTORIZACAO_PDF",
                    "SolicitacaoFerias",
                    solicitacao.getId(),
                    String.format("Autorização PDF anexada à solicitação #%d (%s)", solicitacao.getId(), nomeSanitizado),
                    String.format("Tamanho: %d bytes | PBDOC: %s", salvo.getTamanhoBytes(),
                            solicitacao.getNumeroPbdoc() != null ? solicitacao.getNumeroPbdoc() : "-")
            );
        }
        return salvo;
    }

    @Transactional(readOnly = true)
    public AnexoSolicitacaoFerias buscarPorSolicitacao(Long solicitacaoId) {
        return anexoRepository.findBySolicitacaoFeriasId(solicitacaoId)
                .orElseThrow(() -> new IllegalArgumentException("Esta solicitação não possui autorização em PDF anexada."));
    }

    private boolean ehPdfValido(byte[] bytes) {
        if (bytes == null || bytes.length < 5) {
            return false;
        }
        // Magic bytes de um arquivo PDF: "%PDF-"
        return bytes[0] == 0x25
                && bytes[1] == 0x50
                && bytes[2] == 0x44
                && bytes[3] == 0x46
                && bytes[4] == 0x2D;
    }

    private String sanitizarNomeArquivo(String original, Long solicitacaoId) {
        String fallback = "Autorizacao_Ferias_" + solicitacaoId + ".pdf";
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String apenasNome = original.replace("\\", "/");
        int ultimaBarra = apenasNome.lastIndexOf('/');
        if (ultimaBarra >= 0) {
            apenasNome = apenasNome.substring(ultimaBarra + 1);
        }
        String limpo = apenasNome.replaceAll("[^a-zA-Z0-9._\\- ]", "_").trim();
        if (limpo.isEmpty()) {
            return fallback;
        }
        if (!limpo.toLowerCase().endsWith(".pdf")) {
            limpo = limpo + ".pdf";
        }
        return limpo.length() > 200 ? limpo.substring(0, 196) + ".pdf" : limpo;
    }
}
