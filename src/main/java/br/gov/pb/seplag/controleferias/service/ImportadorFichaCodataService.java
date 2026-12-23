package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.ModalidadeFerias;
import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.dto.ImportacaoCodataConfirmRequest;
import br.gov.pb.seplag.controleferias.dto.ImportacaoCodataConfirmResponse;
import br.gov.pb.seplag.controleferias.dto.ImportacaoCodataPreviewResponse;
import br.gov.pb.seplag.controleferias.dto.ImportacaoCodataPreviewResponse.ItemFeriasCodataDTO;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ImportadorFichaCodataService {

    private static final long TAMANHO_MAXIMO_BYTES = 5L * 1024L * 1024L;
    private static final DateTimeFormatter BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // Captura registros padrão CODATA-PB:
    // "GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO 2025/2026, DE 30 DIAS, DE 23/02/2026 A 24/03/2026. 06/02/2026"
    private static final Pattern PATTERN_FERIAS_CODATA = Pattern.compile(
            "(GOZO\\s+DE\\s+FERIAS|INDENIZACAO\\s+DE\\s+FERIAS|FERIAS\\s+REFERENTE)" +
                    "[^\\d]{0,45}?(?:PERIODO\\s+AQUISITIVO\\s+)?(\\d{4})\\s*[/\\-]\\s*(\\d{4})" +
                    "(?:[^\\d]{0,25}?DE\\s+(\\d{1,2})\\s+DIAS?)?" +
                    "[^\\d]{0,35}?DE\\s+(\\d{2}/\\d{2}/\\d{4})\\s+A\\s+(\\d{2}/\\d{2}/\\d{4})" +
                    "(?:\\s*\\.?\\s*(\\d{2}/\\d{2}/\\d{4}))?",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PATTERN_POSSE = Pattern.compile(
            "POSSE\\s+EM\\s+(\\d{2}/\\d{2}/\\d{4})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PATTERN_PBDOC = Pattern.compile(
            "\\b([A-Z]{2,6}-[A-Z]{2,6}-\\d{4}/\\d{3,8})\\b"
    );

    private final ServidorRepository servidorRepository;
    private final PeriodoAquisitivoRepository periodoRepository;
    private final SolicitacaoFeriasRepository solicitacaoRepository;
    private final AuditoriaService auditoriaService;

    public record ResultadoExtracao(
            LocalDate dataPosseDetectada,
            List<ItemExtraido> itens,
            List<String> avisos
    ) {}

    public record ItemExtraido(
            int anoInicioAquisitivo,
            int anoFimAquisitivo,
            int dias,
            LocalDate dataInicioGozo,
            LocalDate dataFimGozo,
            LocalDate dataDocumento,
            String modalidade,
            String numeroPbdoc,
            String trechoOriginal
    ) {}

    public ImportacaoCodataPreviewResponse analisarPdf(Long servidorId, MultipartFile arquivo) {
        Servidor servidor = servidorRepository.findById(servidorId)
                .orElseThrow(() -> new NoSuchElementException("Servidor não encontrado."));

        String textoExtraido = extrairTextoPdf(arquivo);
        ResultadoExtracao extracao = interpretarTextoCodata(textoExtraido);

        List<SolicitacaoFerias> existentes = solicitacaoRepository
                .findByPeriodoAquisitivoServidorIdAndStatusNotIn(servidorId, List.of("REJEITADA"));

        List<ItemFeriasCodataDTO> itensDto = new ArrayList<>();
        int totalNovos = 0;
        int totalDuplicados = 0;

        for (ItemExtraido item : extracao.itens()) {
            boolean jaExiste = existeSolicitacaoCorrespondente(existentes, item.dataInicioGozo(), item.dias());
            if (jaExiste) {
                totalDuplicados++;
            } else {
                totalNovos++;
            }
            itensDto.add(new ItemFeriasCodataDTO(
                    item.anoInicioAquisitivo(),
                    item.anoFimAquisitivo(),
                    item.anoInicioAquisitivo() + "/" + item.anoFimAquisitivo(),
                    item.dias(),
                    item.dataInicioGozo(),
                    item.dataFimGozo(),
                    item.dataDocumento(),
                    item.modalidade(),
                    item.numeroPbdoc(),
                    jaExiste,
                    item.trechoOriginal()
            ));
        }

        List<String> avisos = new ArrayList<>(extracao.avisos());
        if (extracao.dataPosseDetectada() != null
                && servidor.getDataAdmissao() != null
                && !extracao.dataPosseDetectada().equals(servidor.getDataAdmissao())) {
            avisos.add(String.format(
                    "A ficha funcional da CODATA indica posse inicial em %s (cadastro atual: %s). " +
                            "Você pode optar por alinhar a data de admissão durante a importação.",
                    extracao.dataPosseDetectada().format(BR_DATE),
                    servidor.getDataAdmissao().format(BR_DATE)
            ));
        }

        return new ImportacaoCodataPreviewResponse(
                servidor.getId(),
                servidor.getNome(),
                servidor.getMatricula(),
                servidor.getDataAdmissao(),
                extracao.dataPosseDetectada(),
                itensDto.size(),
                totalNovos,
                totalDuplicados,
                itensDto,
                avisos
        );
    }

    @Transactional
    public ImportacaoCodataConfirmResponse confirmarImportacao(Long servidorId, ImportacaoCodataConfirmRequest request) {
        Servidor servidor = servidorRepository.findById(servidorId)
                .orElseThrow(() -> new NoSuchElementException("Servidor não encontrado."));

        int direitoAnual = Boolean.TRUE.equals(servidor.getOperadorRaioX()) ? 40 : 30;
        boolean dataAdmissaoAtualizada = false;

        if (request.atualizarDataAdmissao() && request.novaDataAdmissao() != null) {
            if (request.novaDataAdmissao().isAfter(LocalDate.now())) {
                throw new IllegalArgumentException("A data de admissão/posse não pode ser futura.");
            }
            if (!request.novaDataAdmissao().equals(servidor.getDataAdmissao())) {
                servidor.setDataAdmissao(request.novaDataAdmissao());
                servidorRepository.save(servidor);
                dataAdmissaoAtualizada = true;

                // Remove apenas períodos vazios (sem solicitações e sem ocorrências) para realinhar com a posse real
                List<PeriodoAquisitivo> periodosExistentes = periodoRepository.findByServidorId(servidorId);
                List<PeriodoAquisitivo> vaziosParaRealinhar = periodosExistentes.stream()
                        .filter(p -> (p.getSolicitacoes() == null || p.getSolicitacoes().isEmpty())
                                && (p.getOcorrencias() == null || p.getOcorrencias().isEmpty()))
                        .toList();
                if (!vaziosParaRealinhar.isEmpty()) {
                    periodoRepository.deleteAll(vaziosParaRealinhar);
                    periodoRepository.flush();
                }
            }
        }

        List<PeriodoAquisitivo> periodosAtuais = new ArrayList<>(periodoRepository.findByServidorId(servidorId));
        List<SolicitacaoFerias> solicitacoesExistentes = new ArrayList<>(
                solicitacaoRepository.findByPeriodoAquisitivoServidorIdAndStatusNotIn(servidorId, List.of("REJEITADA"))
        );

        int importados = 0;
        int ignoradosDuplicados = 0;
        int periodosCriados = 0;

        LocalDate dataAdmissaoBase = servidor.getDataAdmissao();

        List<ImportacaoCodataConfirmRequest.ItemConfirmacaoCodata> ordenados = request.itens().stream()
                .sorted(Comparator.comparingInt(ImportacaoCodataConfirmRequest.ItemConfirmacaoCodata::anoInicioAquisitivo)
                        .thenComparing(ImportacaoCodataConfirmRequest.ItemConfirmacaoCodata::dataInicioGozo))
                .toList();

        for (var item : ordenados) {
            if (existeSolicitacaoCorrespondente(solicitacoesExistentes, item.dataInicioGozo(), item.dias())) {
                ignoradosDuplicados++;
                continue;
            }

            PeriodoAquisitivo periodo = localizarPeriodoCorrespondente(
                    periodosAtuais,
                    item.anoInicioAquisitivo(),
                    item.anoFimAquisitivo()
            );

            if (periodo == null) {
                LocalDate inicioAq = calcularInicioAquisitivo(dataAdmissaoBase, item.anoInicioAquisitivo());
                LocalDate fimAq = inicioAq.plusYears(1).minusDays(1);
                int anoRef = fimAq.getYear();

                periodo = new PeriodoAquisitivo();
                periodo.setServidor(servidor);
                periodo.setAnoReferencia(anoRef);
                periodo.setDataInicio(inicioAq);
                periodo.setDataFim(fimAq);
                periodo.setSaldoDias(direitoAnual);
                periodo = periodoRepository.save(periodo);
                periodosAtuais.add(periodo);
                periodosCriados++;
            }

            ModalidadeFerias modalidade = "INDENIZACAO".equalsIgnoreCase(item.modalidade())
                    ? ModalidadeFerias.INDENIZACAO
                    : ModalidadeFerias.GOZO;

            SolicitacaoFerias nova = new SolicitacaoFerias();
            nova.setPeriodoAquisitivo(periodo);
            nova.setModalidade(modalidade);
            nova.setDataInicioGozo(modalidade == ModalidadeFerias.GOZO ? item.dataInicioGozo() : null);
            nova.setDiasSolicitados(item.dias());
            nova.setAbonoPecuniario(false);
            String pbdoc = (item.numeroPbdoc() != null && !item.numeroPbdoc().isBlank())
                    ? item.numeroPbdoc().trim().toUpperCase()
                    : "CODATA-HIST";
            nova.setNumeroPbdoc(pbdoc);
            nova.setStatus("APROVADA");

            int saldoAtual = periodo.getSaldoDias() != null ? periodo.getSaldoDias() : direitoAnual;
            periodo.setSaldoDias(Math.max(0, saldoAtual - item.dias()));
            periodoRepository.save(periodo);

            SolicitacaoFerias salva = solicitacaoRepository.save(nova);
            solicitacoesExistentes.add(salva);
            importados++;
        }

        // Garante que o ciclo aquisitivo vigente/em andamento também exista alinhado após a importação
        if (dataAdmissaoBase != null && !dataAdmissaoBase.isAfter(LocalDate.now())) {
            periodosCriados += garantirCiclosAteHoje(servidor, periodosAtuais, dataAdmissaoBase, direitoAnual);
        }

        if (auditoriaService != null) {
            auditoriaService.registrar(
                    "SERVIDOR",
                    "IMPORTAR_FICHA_CODATA",
                    "Servidor",
                    servidor.getId(),
                    String.format("Ficha CODATA-PB importada para %s (MAT %s): %d registro(s) de férias",
                            servidor.getNome(), servidor.getMatricula(), importados),
                    String.format("Importados: %d | Duplicados ignorados: %d | Ciclos criados: %d | Posse atualizada: %s",
                            importados, ignoradosDuplicados, periodosCriados, dataAdmissaoAtualizada ? "Sim" : "Não")
            );
        }

        String mensagem = String.format(
                "Importação concluída: %d registro(s) de férias importado(s)%s.",
                importados,
                ignoradosDuplicados > 0 ? " (" + ignoradosDuplicados + " duplicado(s) ignorado(s))" : ""
        );

        return new ImportacaoCodataConfirmResponse(
                importados,
                ignoradosDuplicados,
                periodosCriados,
                dataAdmissaoAtualizada,
                mensagem
        );
    }

    public ResultadoExtracao interpretarTextoCodata(String textoBruto) {
        if (textoBruto == null || textoBruto.isBlank()) {
            return new ResultadoExtracao(null, List.of(), List.of(
                    "O PDF não contém texto selecionável. Certifique-se de baixar o PDF diretamente pelo Portal do Servidor da Paraíba (CODATA-PB)."
            ));
        }

        String semAcentos = Normalizer.normalize(textoBruto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        String textoCompacto = semAcentos.replaceAll("\\s+", " ").trim();

        // 1. Detecta a data de posse mais antiga
        LocalDate posseMaisAntiga = null;
        Matcher mPosse = PATTERN_POSSE.matcher(textoCompacto);
        while (mPosse.find()) {
            LocalDate dt = parseDataBr(mPosse.group(1));
            if (dt != null && !dt.isAfter(LocalDate.now())) {
                if (posseMaisAntiga == null || dt.isBefore(posseMaisAntiga)) {
                    posseMaisAntiga = dt;
                }
            }
        }

        // 2. Extrai todos os blocos de férias da ficha CODATA
        List<ItemExtraido> itens = new ArrayList<>();
        Set<String> chavesVistas = new LinkedHashSet<>();
        List<String> avisos = new ArrayList<>();

        Matcher matcher = PATTERN_FERIAS_CODATA.matcher(textoCompacto);
        while (matcher.find()) {
            String tipoTexto = matcher.group(1).toUpperCase();
            int anoIni = Integer.parseInt(matcher.group(2));
            int anoFim = Integer.parseInt(matcher.group(3));
            String diasStr = matcher.group(4);
            LocalDate inicioGozo = parseDataBr(matcher.group(5));
            LocalDate fimGozo = parseDataBr(matcher.group(6));
            LocalDate dataDoc = matcher.group(7) != null ? parseDataBr(matcher.group(7)) : null;

            if (inicioGozo == null || fimGozo == null) {
                avisos.add("Registro de férias ignorado por data inválida: " + matcher.group(0));
                continue;
            }

            int dias;
            if (diasStr != null && !diasStr.isBlank()) {
                dias = Integer.parseInt(diasStr);
            } else {
                long diff = ChronoUnit.DAYS.between(inicioGozo, fimGozo) + 1;
                dias = (int) Math.max(1, Math.min(40, diff));
            }

            if (dias < 1 || dias > 40) {
                avisos.add("Registro com quantidade de dias fora do padrão (" + dias + "d): " + matcher.group(0));
                continue;
            }

            String modalidade = tipoTexto.contains("INDENIZ") ? "INDENIZACAO" : "GOZO";
            String trecho = matcher.group(0).trim();
            Matcher mPbdoc = PATTERN_PBDOC.matcher(trecho);
            String numeroPbdoc = mPbdoc.find() ? mPbdoc.group(1) : "CODATA-HIST";

            String chaveDedup = anoIni + "-" + anoFim + "-" + inicioGozo + "-" + dias;
            if (chavesVistas.add(chaveDedup)) {
                itens.add(new ItemExtraido(
                        anoIni,
                        anoFim,
                        dias,
                        inicioGozo,
                        fimGozo,
                        dataDoc,
                        modalidade,
                        numeroPbdoc,
                        trecho
                ));
            }
        }

        itens.sort(Comparator.comparingInt(ItemExtraido::anoInicioAquisitivo)
                .thenComparing(ItemExtraido::dataInicioGozo));

        if (itens.isEmpty()) {
            avisos.add("Nenhum registro no formato 'GOZO DE FERIAS REFERENTE AO PERIODO AQUISITIVO AAAA/AAAA' foi encontrado neste PDF.");
        }

        return new ResultadoExtracao(posseMaisAntiga, itens, avisos);
    }

    private String extrairTextoPdf(MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Selecione o arquivo PDF da Ficha Funcional CODATA-PB.");
        }
        if (arquivo.getSize() > TAMANHO_MAXIMO_BYTES) {
            throw new IllegalArgumentException("O arquivo PDF excede o limite máximo de 5 MB.");
        }
        try {
            byte[] bytes = arquivo.getBytes();
            if (bytes.length < 5
                    || bytes[0] != '%'
                    || bytes[1] != 'P'
                    || bytes[2] != 'D'
                    || bytes[3] != 'F'
                    || bytes[4] != '-') {
                throw new IllegalArgumentException("Arquivo inválido: envie um documento PDF válido baixado da CODATA-PB.");
            }
            try (PDDocument doc = Loader.loadPDF(bytes)) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setSortByPosition(true);
                return stripper.getText(doc);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Não foi possível ler o PDF enviado. Verifique se o arquivo não está corrompido ou protegido por senha.");
        }
    }

    private LocalDate parseDataBr(String valor) {
        if (valor == null || valor.isBlank()) return null;
        try {
            return LocalDate.parse(valor.trim(), BR_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private boolean existeSolicitacaoCorrespondente(
            List<SolicitacaoFerias> existentes,
            LocalDate dataInicioGozo,
            int dias
    ) {
        for (SolicitacaoFerias s : existentes) {
            if ("INTERROMPIDA".equals(s.getStatus()) || "REJEITADA".equals(s.getStatus())) {
                continue;
            }
            if (dataInicioGozo != null
                    && dataInicioGozo.equals(s.getDataInicioGozo())
                    && s.getDiasSolicitados() != null
                    && s.getDiasSolicitados() == dias) {
                return true;
            }
        }
        return false;
    }

    private PeriodoAquisitivo localizarPeriodoCorrespondente(
            List<PeriodoAquisitivo> periodos,
            int anoInicioAquisitivo,
            int anoFimAquisitivo
    ) {
        // 1. Match exato pelo ano de início da aquisição (funciona tanto para 01/01 quanto para 02/02)
        for (PeriodoAquisitivo p : periodos) {
            if (p.getDataInicio() != null && p.getDataInicio().getYear() == anoInicioAquisitivo) {
                return p;
            }
        }
        // 2. Fallback por anoReferencia == anoFimAquisitivo
        for (PeriodoAquisitivo p : periodos) {
            if (p.getAnoReferencia() != null && p.getAnoReferencia() == anoFimAquisitivo) {
                return p;
            }
        }
        return null;
    }

    private LocalDate calcularInicioAquisitivo(LocalDate dataAdmissao, int anoInicio) {
        if (dataAdmissao == null) {
            return LocalDate.of(anoInicio, 1, 1);
        }
        int mes = dataAdmissao.getMonthValue();
        int dia = Math.min(dataAdmissao.getDayOfMonth(), LocalDate.of(anoInicio, mes, 1).lengthOfMonth());
        return LocalDate.of(anoInicio, mes, dia);
    }

    private int garantirCiclosAteHoje(
            Servidor servidor,
            List<PeriodoAquisitivo> periodosAtuais,
            LocalDate dataAdmissao,
            int direitoAnual
    ) {
        int criados = 0;
        LocalDate hoje = LocalDate.now();
        LocalDate cursor = dataAdmissao;

        while (!cursor.isAfter(hoje)) {
            final int anoCursor = cursor.getYear();
            boolean jaTem = periodosAtuais.stream()
                    .anyMatch(p -> p.getDataInicio() != null && p.getDataInicio().getYear() == anoCursor);
            LocalDate fim = cursor.plusYears(1).minusDays(1);
            if (!jaTem) {
                PeriodoAquisitivo novo = new PeriodoAquisitivo();
                novo.setServidor(servidor);
                novo.setAnoReferencia(fim.getYear());
                novo.setDataInicio(cursor);
                novo.setDataFim(fim);
                novo.setSaldoDias(direitoAnual);
                novo = periodoRepository.save(novo);
                periodosAtuais.add(novo);
                criados++;
            }
            cursor = fim.plusDays(1);
        }
        return criados;
    }
}
