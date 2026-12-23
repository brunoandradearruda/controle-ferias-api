package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresConfirmRequest;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresConfirmResponse;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresConfirmResponse.ServidorImportadoResumo;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresPreviewResponse;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresPreviewResponse.LinhaServidorPreviewDTO;
import br.gov.pb.seplag.controleferias.dto.ServidorCreateRequest;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFDataValidationHelper;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Serviço de importação em lote de servidores via planilha Excel (.xlsx) ou CSV (.csv).
 * Alinhado à estrutura organizacional oficial do Decreto Estadual nº 41.537/2021 (SEPLAG-PB).
 */
@Service
@RequiredArgsConstructor
public class ImportacaoServidoresService {

    private static final long TAMANHO_MAXIMO_BYTES = 5L * 1024L * 1024L;
    private static final int LIMITE_MAXIMO_LINHAS = 1000;
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final List<DateTimeFormatter> FORMATOS_DATA = List.of(
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("d/M/yyyy"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy")
    );

    public static final List<String> SETORES_OFICIAIS_SEPLAG = List.of(
            "Gabinete do Secretário de Estado (SEPLAG)",
            "Gabinete do Secretário Executivo de Parcerias Público-Privadas (SEPPP)",
            "Gabinete do Secretário Executivo do Orçamento Democrático Estadual (SEODE)",
            "Chefia de Gabinete (SEPLAG)",
            "Assessoria Jurídica (ASJUR)",
            "Assessoria Técnico-Normativa e Controle Interno",
            "Gerência de Administração",
            "Subgerência de Recursos Humanos",
            "Subgerência de Apoio Administrativo",
            "Gerência de Planejamento, Orçamento e Finanças",
            "Subgerência de Planejamento, Orçamento e Finanças",
            "Gerência de Tecnologia da Informação",
            "Subgerência de Desenvolvimento e Suporte",
            "Diretoria Executiva de Gestão Estratégica e Captação de Recursos (DIREGE)",
            "Gerência Executiva do Sistema Integrado de Gestão de Obras (SIGO)",
            "Gerência Operacional do Sistema Integrado de Gestão de Obras (SIGO)",
            "Diretoria Executiva do Sistema Estadual de Planejamento (DIPLAN)",
            "Gerência Executiva de Planos e Programas",
            "Gerência Executiva de Acompanhamento, Controle e Avaliação",
            "Gerência Executiva de Desenvolvimento Municipal e Regional",
            "Gerência Operacional de Estudos e Projetos Municipais",
            "Núcleo de Projetos Socioeducativos",
            "Núcleo de Projetos de Produtos Históricos e Culturais",
            "Gerência Operacional de Informações",
            "Núcleo de Estatística",
            "Núcleo de Geoprocessamento e Banco de Dados",
            "Núcleo de Biblioteca e Documentos",
            "Gerência Operacional de Cadastros",
            "Núcleo de Legislação Municipal",
            "Diretoria Executiva de Programação Orçamentária Estadual (DIPROR)",
            "Gerência Executiva de Programação, Acompanhamento e Avaliação Orçamentária",
            "Gerência Executiva de Administração de Fundos (FDE / FUNCEP)",
            "Diretoria Executiva de Coordenação e Governança das Empresas Estatais",
            "Gerência Executiva de Estudos e Projetos (SEPPP)",
            "Gerência Operacional de Estudos e Projetos (SEPPP)",
            "Gerência Executiva de Análise Financeira e Orçamentária (SEPPP)",
            "Gerência Operacional de Análise Financeira e Orçamentária (SEPPP)",
            "Chefia de Gabinete (SEODE)",
            "Gerência Executiva do Cerimonial (SEODE)",
            "Gerência Executiva de Acompanhamento e Formação (SEODE)",
            "Gerência Operacional de Apoio Administrativo (SEODE)",
            "Gerência Regional de Acompanhamento e Formação (SEODE)",
            "Comitê Gestor do Gasto Público",
            "Comitê de Gestão Estadual"
    );

    private static final Map<String, String> MAPA_SETORES_CANONICOS = construirMapaSetoresCanonicos();

    private final ServidorRepository servidorRepository;
    private final ServidorService servidorService;
    private final AuditoriaService auditoriaService;

    private static Map<String, String> construirMapaSetoresCanonicos() {
        Map<String, String> mapa = new HashMap<>();
        for (String setor : SETORES_OFICIAIS_SEPLAG) {
            mapa.put(normalizarChave(setor), setor);
        }
        return mapa;
    }

    public byte[] gerarModeloCsv() {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // UTF-8 BOM para abrir acentos perfeitamente no Excel BR
        sb.append("Matricula;Nome Completo;Email;Telefone;Cargo / Funcao;Setor / Lotacao;Data de Admissao;Operador Raios X\r\n");
        sb.append("123.456-7;MARIA DA SILVA SANTOS;maria.santos@seplag.pb.gov.br;(83) 99999-1234;SUBGERENTE DE RECURSOS HUMANOS;Subgerência de Recursos Humanos;15/03/2020;Não\r\n");
        sb.append("234.567-8;JOSE OLIVEIRA PEREIRA;jose.pereira@seplag.pb.gov.br;(83) 98888-5678;ASSESSOR DE GABINETE (SEPLAG);Gabinete do Secretário de Estado (SEPLAG);02/02/2026;Não\r\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] gerarModeloXlsx() {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XSSFSheet sheetServidores = wb.createSheet("Servidores");
            XSSFSheet sheetSetores = wb.createSheet("Setores_SEPLAG");

            // Estilos
            CellStyle headerStyle = wb.createCellStyle();
            headerStyle.setFillForegroundColor(new XSSFColor(new byte[]{11, 37, 69}, null));
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.LEFT);
            headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            XSSFFont headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerFont.setFontHeightInPoints((short) 10);
            headerStyle.setFont(headerFont);

            CellStyle exemploStyle = wb.createCellStyle();
            exemploStyle.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 241, (byte) 245, (byte) 249}, null));
            exemploStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            // Cabeçalho Aba 1
            String[] colunas = {
                    "Matrícula",
                    "Nome Completo",
                    "E-mail (opcional)",
                    "Telefone (opcional)",
                    "Cargo / Função",
                    "Setor / Lotação",
                    "Data de Admissão (DD/MM/AAAA)",
                    "Operador Raios X (Sim/Não)"
            };
            Row headerRow = sheetServidores.createRow(0);
            headerRow.setHeightInPoints(26);
            for (int i = 0; i < colunas.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(colunas[i]);
                cell.setCellStyle(headerStyle);
            }

            // 2 linhas de exemplo ilustrativo (podem ser substituídas pelo usuário)
            String[][] exemplos = {
                    {"123.456-7", "MARIA DA SILVA SANTOS", "maria.santos@seplag.pb.gov.br", "(83) 99999-1234", "SUBGERENTE DE RECURSOS HUMANOS", "Subgerência de Recursos Humanos", "15/03/2020", "Não"},
                    {"234.567-8", "JOSE OLIVEIRA PEREIRA", "jose.pereira@seplag.pb.gov.br", "(83) 98888-5678", "ASSESSOR DE GABINETE (SEPLAG)", "Gabinete do Secretário de Estado (SEPLAG)", "02/02/2026", "Não"}
            };
            for (int r = 0; r < exemplos.length; r++) {
                Row row = sheetServidores.createRow(r + 1);
                for (int c = 0; c < exemplos[r].length; c++) {
                    Cell cell = row.createCell(c);
                    cell.setCellValue(exemplos[r][c]);
                    cell.setCellStyle(exemploStyle);
                }
            }

            int[] larguras = {16, 34, 30, 20, 36, 46, 26, 24};
            for (int i = 0; i < larguras.length; i++) {
                sheetServidores.setColumnWidth(i, larguras[i] * 256);
            }
            sheetServidores.createFreezePane(0, 1);

            // Aba 2: Setores oficiais do Decreto 41.537/2021 + instruções
            Row h2 = sheetSetores.createRow(0);
            h2.setHeightInPoints(24);
            Cell c20 = h2.createCell(0);
            c20.setCellValue("Unidades / Setores Oficiais (Decreto nº 41.537/2021)");
            c20.setCellStyle(headerStyle);
            Cell c21 = h2.createCell(2);
            c21.setCellValue("Instruções de Preenchimento");
            c21.setCellStyle(headerStyle);

            for (int i = 0; i < SETORES_OFICIAIS_SEPLAG.size(); i++) {
                Row row = sheetSetores.createRow(i + 1);
                row.createCell(0).setCellValue(SETORES_OFICIAIS_SEPLAG.get(i));
            }
            String[] instrucoes = {
                    "1. Preencha os servidores na aba 'Servidores' (substitua ou apague as 2 linhas de exemplo).",
                    "2. Matrícula aceita 000.000-0 ou apenas os 7 dígitos (ex: 1234567).",
                    "3. E-mail é opcional, mas se preenchido deve ser um endereço válido.",
                    "4. Setor / Lotação possui lista suspensa com as 44 unidades oficiais da SEPLAG-PB.",
                    "5. Data de Admissão aceita DD/MM/AAAA ou formato nativo de data do Excel (não pode ser futura).",
                    "6. Operador Raios X (Art. 80): informe 'Sim' ou 'Não' (vazio = Não).",
                    "7. Servidores admitidos no ano atual recebem o 1º período aquisitivo automaticamente."
            };
            for (int i = 0; i < instrucoes.length; i++) {
                Row row = sheetSetores.getRow(i + 1);
                if (row == null) row = sheetSetores.createRow(i + 1);
                row.createCell(2).setCellValue(instrucoes[i]);
            }
            sheetSetores.setColumnWidth(0, 62 * 256);
            sheetSetores.setColumnWidth(1, 4 * 256);
            sheetSetores.setColumnWidth(2, 74 * 256);

            // Data validation dropdowns nas linhas 2..500 da aba Servidores (col 5 = Setor, col 7 = Raios X)
            XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheetServidores);
            String formulaSetores = "Setores_SEPLAG!$A$2:$A$" + (SETORES_OFICIAIS_SEPLAG.size() + 1);
            DataValidationConstraint constraintSetores = dvHelper.createFormulaListConstraint(formulaSetores);
            DataValidation dvSetores = dvHelper.createValidation(constraintSetores, new CellRangeAddressList(1, 500, 5, 5));
            dvSetores.setShowErrorBox(false); // Permite unidade customizada sem bloquear
            sheetServidores.addValidationData(dvSetores);

            DataValidationConstraint constraintRaioX = dvHelper.createExplicitListConstraint(new String[]{"Não", "Sim"});
            DataValidation dvRaioX = dvHelper.createValidation(constraintRaioX, new CellRangeAddressList(1, 500, 7, 7));
            dvRaioX.setShowErrorBox(false);
            sheetServidores.addValidationData(dvRaioX);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Não foi possível gerar a planilha modelo Excel.", e);
        }
    }

    public ImportacaoServidoresPreviewResponse analisarPlanilha(MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Envie um arquivo de planilha (.xlsx ou .csv) para análise.");
        }
        if (arquivo.getSize() > TAMANHO_MAXIMO_BYTES) {
            throw new IllegalArgumentException("A planilha excede o limite máximo permitido de 5 MB.");
        }

        String nomeArquivo = arquivo.getOriginalFilename() != null ? arquivo.getOriginalFilename().trim() : "planilha";
        String nomeLower = nomeArquivo.toLowerCase(Locale.ROOT);

        List<LinhaBruta> linhasBrutas;
        try {
            byte[] bytes = arquivo.getBytes();
            if (nomeLower.endsWith(".xlsx")) {
                linhasBrutas = lerXlsx(bytes);
            } else if (nomeLower.endsWith(".csv") || nomeLower.endsWith(".txt")) {
                linhasBrutas = lerCsv(bytes);
            } else {
                throw new IllegalArgumentException("Formato não suportado. Envie um arquivo Excel (.xlsx) ou CSV (.csv).");
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Não foi possível ler a planilha enviada. Verifique se o arquivo não está corrompido ou protegido por senha.");
        }

        if (linhasBrutas.isEmpty()) {
            throw new IllegalArgumentException("A planilha está vazia.");
        }

        LinhaBruta cabecalho = linhasBrutas.get(0);
        Map<String, Integer> mapaColunas = mapearColunasCabecalho(cabecalho.valores());

        List<String> colunasObrigatoriasFaltantes = new ArrayList<>();
        if (!mapaColunas.containsKey("matricula")) colunasObrigatoriasFaltantes.add("Matrícula");
        if (!mapaColunas.containsKey("nome")) colunasObrigatoriasFaltantes.add("Nome Completo");
        if (!mapaColunas.containsKey("cargo")) colunasObrigatoriasFaltantes.add("Cargo");
        if (!mapaColunas.containsKey("lotacao")) colunasObrigatoriasFaltantes.add("Setor / Lotação");
        if (!mapaColunas.containsKey("dataAdmissao")) colunasObrigatoriasFaltantes.add("Data de Admissão");

        if (!colunasObrigatoriasFaltantes.isEmpty()) {
            throw new IllegalArgumentException(
                    "Colunas obrigatórias não encontradas no cabeçalho da planilha: "
                            + String.join(", ", colunasObrigatoriasFaltantes)
                            + ". Baixe a planilha modelo para garantir o formato correto."
            );
        }

        List<String> avisosGerais = new ArrayList<>();
        int limiteProcessamento = linhasBrutas.size();
        if (linhasBrutas.size() - 1 > LIMITE_MAXIMO_LINHAS) {
            avisosGerais.add("A planilha excede " + LIMITE_MAXIMO_LINHAS + " linhas. Apenas as primeiras "
                    + LIMITE_MAXIMO_LINHAS + " linhas de dados foram analisadas.");
            limiteProcessamento = LIMITE_MAXIMO_LINHAS + 1;
        }

        Set<String> matriculasExistentesNoBanco = new HashSet<>();
        servidorRepository.findAll().forEach(s -> {
            if (s.getMatricula() != null) {
                matriculasExistentesNoBanco.add(s.getMatricula().trim());
            }
        });

        Set<String> matriculasVistasNaPlanilha = new HashSet<>();
        LocalDate hoje = LocalDate.now();
        int anoAtual = hoje.getYear();

        List<LinhaServidorPreviewDTO> linhasPreview = new ArrayList<>();
        int totalValidas = 0;
        int totalDuplicadas = 0;
        int totalInvalidas = 0;
        int totalNovatos = 0;

        for (int i = 1; i < limiteProcessamento; i++) {
            LinhaBruta bruta = linhasBrutas.get(i);
            if (linhaTotalmenteVazia(bruta.valores())) {
                continue;
            }

            List<String> erros = new ArrayList<>();
            List<String> avisos = new ArrayList<>();

            String rawMatricula = valorColuna(bruta.valores(), mapaColunas.get("matricula"));
            String rawNome = valorColuna(bruta.valores(), mapaColunas.get("nome"));
            String rawEmail = valorColuna(bruta.valores(), mapaColunas.get("email"));
            String rawTelefone = valorColuna(bruta.valores(), mapaColunas.get("telefone"));
            String rawCargo = valorColuna(bruta.valores(), mapaColunas.get("cargo"));
            String rawLotacao = valorColuna(bruta.valores(), mapaColunas.get("lotacao"));
            String rawAdmissao = valorColuna(bruta.valores(), mapaColunas.get("dataAdmissao"));
            String rawRaioX = valorColuna(bruta.valores(), mapaColunas.get("operadorRaioX"));

            // 1. Matrícula
            String matriculaFormatada = formatarMatricula(rawMatricula);
            if (matriculaFormatada == null) {
                erros.add("Matrícula inválida (esperado 7 dígitos no padrão 000.000-0).");
                matriculaFormatada = rawMatricula.trim();
            }

            // 2. Nome
            String nomeNorm = rawNome.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
            if (nomeNorm.length() < 3) {
                erros.add("Nome completo deve ter no mínimo 3 caracteres.");
            } else if (nomeNorm.length() > 150) {
                erros.add("Nome completo excede 150 caracteres.");
            }

            // 3. E-mail (opcional)
            String emailNorm = rawEmail.trim().toLowerCase(Locale.ROOT);
            if (emailNorm.isEmpty()) {
                emailNorm = null;
            } else if (emailNorm.length() > 150 || !EMAIL_PATTERN.matcher(emailNorm).matches()) {
                erros.add("E-mail em formato inválido.");
            }

            // 3b. Telefone (opcional)
            String telefoneNorm = null;
            if (!rawTelefone.trim().isEmpty()) {
                String formatado = formatarTelefone(rawTelefone);
                if (formatado == null) {
                    erros.add("Telefone inválido (informe DDD + número com 10 ou 11 dígitos).");
                    telefoneNorm = rawTelefone.trim();
                } else {
                    telefoneNorm = formatado;
                }
            }

            // 4. Cargo
            String cargoNorm = rawCargo.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
            if (cargoNorm.isEmpty()) {
                erros.add("Cargo / Função é obrigatório.");
            } else if (cargoNorm.length() > 120) {
                erros.add("Cargo excede 120 caracteres.");
            }

            // 5. Lotação
            String lotacaoNorm = rawLotacao.trim().replaceAll("\\s+", " ");
            if (lotacaoNorm.isEmpty()) {
                erros.add("Setor / Lotação é obrigatório.");
            } else if (lotacaoNorm.length() > 120) {
                erros.add("Setor / Lotação excede 120 caracteres.");
            } else {
                String canonico = MAPA_SETORES_CANONICOS.get(normalizarChave(lotacaoNorm));
                if (canonico != null) {
                    lotacaoNorm = canonico;
                } else {
                    avisos.add("Setor fora da lista oficial do Decreto nº 41.537/2021 (será aceito como informado).");
                }
            }

            // 6. Data de Admissão
            LocalDate dataAdmissao = parsearData(rawAdmissao);
            if (dataAdmissao == null) {
                erros.add("Data de admissão ausente ou inválida (use DD/MM/AAAA ou AAAA-MM-DD).");
            } else if (dataAdmissao.isAfter(hoje)) {
                erros.add("Data de admissão não pode ser futura.");
            }

            // 7. Operador Raios X
            boolean operadorRaioX = false;
            if (!rawRaioX.trim().isEmpty()) {
                Boolean parsedRaioX = parsearBooleano(rawRaioX);
                if (parsedRaioX == null) {
                    avisos.add("Valor de Raios X não reconhecido ('" + rawRaioX.trim() + "'); considerado como Não.");
                } else {
                    operadorRaioX = parsedRaioX;
                }
            }

            // Status consolidado da linha
            String status;
            if (!erros.isEmpty()) {
                status = "INVALIDA";
                totalInvalidas++;
            } else if (matriculasExistentesNoBanco.contains(matriculaFormatada)) {
                status = "DUPLICADA_BANCO";
                erros.add("Matrícula já cadastrada no sistema.");
                totalDuplicadas++;
            } else if (!matriculasVistasNaPlanilha.add(matriculaFormatada)) {
                status = "DUPLICADA_PLANILHA";
                erros.add("Matrícula repetida em outra linha desta mesma planilha.");
                totalDuplicadas++;
            } else {
                status = "VALIDA";
                totalValidas++;
            }

            boolean novato = dataAdmissao != null && dataAdmissao.getYear() == anoAtual;
            if ("VALIDA".equals(status) && novato) {
                totalNovatos++;
            }

            linhasPreview.add(new LinhaServidorPreviewDTO(
                    bruta.numeroLinha(),
                    matriculaFormatada,
                    nomeNorm,
                    emailNorm,
                    telefoneNorm,
                    cargoNorm,
                    lotacaoNorm,
                    dataAdmissao,
                    operadorRaioX,
                    status,
                    novato,
                    erros,
                    avisos
            ));
        }

        if (linhasPreview.isEmpty()) {
            throw new IllegalArgumentException("Nenhuma linha de dados encontrada abaixo do cabeçalho da planilha.");
        }

        return new ImportacaoServidoresPreviewResponse(
                nomeArquivo,
                linhasPreview.size(),
                totalValidas,
                totalDuplicadas,
                totalInvalidas,
                totalNovatos,
                avisosGerais,
                linhasPreview
        );
    }

    @Transactional
    public ImportacaoServidoresConfirmResponse confirmarImportacao(ImportacaoServidoresConfirmRequest request) {
        if (request == null || request.servidores() == null || request.servidores().isEmpty()) {
            throw new IllegalArgumentException("Nenhum servidor selecionado para importação.");
        }
        if (request.servidores().size() > LIMITE_MAXIMO_LINHAS) {
            throw new IllegalArgumentException("O limite máximo por lote é de " + LIMITE_MAXIMO_LINHAS + " servidores.");
        }

        int anoAtual = LocalDate.now().getYear();
        List<ServidorImportadoResumo> criados = new ArrayList<>();
        List<String> ignorados = new ArrayList<>();
        Set<String> matriculasNoLote = new HashSet<>();
        int totalComPeriodoInicial = 0;

        for (ServidorCreateRequest item : request.servidores()) {
            String matricula = item.matricula().trim();

            if (!matriculasNoLote.add(matricula)) {
                ignorados.add(matricula + " — " + item.nome().trim() + ": matrícula duplicada no mesmo lote.");
                continue;
            }
            if (servidorRepository.existsByMatricula(matricula)) {
                ignorados.add(matricula + " — " + item.nome().trim() + ": matrícula já existente no banco.");
                continue;
            }

            Servidor servidor = new Servidor();
            servidor.setMatricula(matricula);
            servidor.setNome(item.nome().trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT));
            servidor.setEmail(item.email() != null && !item.email().isBlank()
                    ? item.email().trim().toLowerCase(Locale.ROOT)
                    : null);
            servidor.setTelefone(item.telefone() != null && !item.telefone().isBlank()
                    ? Optional.ofNullable(formatarTelefone(item.telefone())).orElse(item.telefone().trim())
                    : null);
            servidor.setCargo(item.cargo().trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT));
            String lotLimpa = item.lotacao().trim().replaceAll("\\s+", " ");
            servidor.setLotacao(MAPA_SETORES_CANONICOS.getOrDefault(normalizarChave(lotLimpa), lotLimpa));
            servidor.setDataAdmissao(item.dataAdmissao());
            servidor.setOperadorRaioX(Boolean.TRUE.equals(item.operadorRaioX()));
            servidor.setAtivo(true);

            Servidor salvo = servidorService.cadastrar(servidor);
            boolean periodoInicial = salvo.getDataAdmissao() != null && salvo.getDataAdmissao().getYear() == anoAtual;
            if (periodoInicial) {
                totalComPeriodoInicial++;
            }

            criados.add(new ServidorImportadoResumo(
                    salvo.getId(),
                    salvo.getMatricula(),
                    salvo.getNome(),
                    salvo.getLotacao(),
                    periodoInicial
            ));
        }

        if (auditoriaService != null) {
            auditoriaService.registrar(
                    "SERVIDOR",
                    "IMPORTAR_SERVIDORES_LOTE",
                    "Servidor",
                    null,
                    String.format("Importação em lote: %d servidor(es) cadastrado(s), %d ignorado(s)",
                            criados.size(), ignorados.size()),
                    String.format("Arquivo: %s | Recebidos: %d | Com 1º período automático: %d",
                            request.nomeArquivo() != null && !request.nomeArquivo().isBlank()
                                    ? request.nomeArquivo().trim()
                                    : "Planilha",
                            request.servidores().size(),
                            totalComPeriodoInicial)
            );
        }

        return new ImportacaoServidoresConfirmResponse(
                request.servidores().size(),
                criados.size(),
                ignorados.size(),
                totalComPeriodoInicial,
                criados,
                ignorados
        );
    }

    // =========================================================================
    // LEITORES DE PLANILHA (.xlsx e .csv) E NORMALIZADORES
    // =========================================================================

    private record LinhaBruta(int numeroLinha, List<String> valores) {}

    private List<LinhaBruta> lerXlsx(byte[] bytes) throws IOException {
        List<LinhaBruta> resultado = new ArrayList<>();
        DataFormatter formatter = new DataFormatter(Locale.forLanguageTag("pt-BR"));
        DateTimeFormatter isoFmt = DateTimeFormatter.ISO_LOCAL_DATE;

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
            if (sheet == null) return resultado;

            int ultimaLinha = sheet.getLastRowNum();
            int maxColunas = 0;

            for (int r = 0; r <= ultimaLinha; r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                int lastCell = Math.max(row.getLastCellNum(), maxColunas);
                if (r == 0) {
                    maxColunas = Math.max(1, row.getLastCellNum());
                    lastCell = maxColunas;
                }

                List<String> valores = new ArrayList<>(lastCell);
                for (int c = 0; c < lastCell; c++) {
                    Cell cell = row.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    valores.add(extrairTextoCelula(cell, formatter, isoFmt));
                }
                resultado.add(new LinhaBruta(r + 1, valores));
            }
        }
        return resultado;
    }

    private String extrairTextoCelula(Cell cell, DataFormatter formatter, DateTimeFormatter isoFmt) {
        if (cell == null) return "";
        CellType tipo = cell.getCellType();
        if (tipo == CellType.FORMULA) {
            tipo = cell.getCachedFormulaResultType();
        }
        return switch (tipo) {
            case STRING -> cell.getStringCellValue() != null ? cell.getStringCellValue().trim() : "";
            case BOOLEAN -> cell.getBooleanCellValue() ? "Sim" : "Não";
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    Date dt = cell.getDateCellValue();
                    LocalDate localDate = dt.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
                    yield localDate.format(isoFmt);
                }
                double val = cell.getNumericCellValue();
                if (val == Math.floor(val) && !Double.isInfinite(val)) {
                    yield String.valueOf((long) val);
                }
                yield formatter.formatCellValue(cell).trim();
            }
            default -> "";
        };
    }

    private List<LinhaBruta> lerCsv(byte[] bytes) throws IOException {
        Charset charset = detectarCharset(bytes);
        List<LinhaBruta> resultado = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes), charset))) {
            String linha;
            int numeroLinha = 0;
            char separador = ';';
            boolean separadorDetectado = false;

            while ((linha = reader.readLine()) != null) {
                numeroLinha++;
                if (numeroLinha == 1 && !linha.isEmpty() && linha.charAt(0) == '\uFEFF') {
                    linha = linha.substring(1);
                }
                if (linha.trim().isEmpty()) continue;

                if (!separadorDetectado) {
                    separador = detectarSeparadorCsv(linha);
                    separadorDetectado = true;
                }
                resultado.add(new LinhaBruta(numeroLinha, quebrarLinhaCsv(linha, separador)));
            }
        }
        return resultado;
    }

    private Charset detectarCharset(byte[] bytes) {
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xEF
                && (bytes[1] & 0xFF) == 0xBB
                && (bytes[2] & 0xFF) == 0xBF) {
            return StandardCharsets.UTF_8;
        }
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return StandardCharsets.UTF_8;
        } catch (CharacterCodingException e) {
            return Charset.forName("windows-1252");
        }
    }

    private char detectarSeparadorCsv(String headerLine) {
        long pontoVirgula = headerLine.chars().filter(ch -> ch == ';').count();
        long virgula = headerLine.chars().filter(ch -> ch == ',').count();
        long tab = headerLine.chars().filter(ch -> ch == '\t').count();
        if (pontoVirgula >= virgula && pontoVirgula >= tab && pontoVirgula > 0) return ';';
        if (tab >= virgula && tab > 0) return '\t';
        return ',';
    }

    private List<String> quebrarLinhaCsv(String linha, char separador) {
        List<String> campos = new ArrayList<>();
        StringBuilder atual = new StringBuilder();
        boolean dentroAspas = false;

        for (int i = 0; i < linha.length(); i++) {
            char c = linha.charAt(i);
            if (c == '"') {
                if (dentroAspas && i + 1 < linha.length() && linha.charAt(i + 1) == '"') {
                    atual.append('"');
                    i++;
                } else {
                    dentroAspas = !dentroAspas;
                }
            } else if (c == separador && !dentroAspas) {
                campos.add(atual.toString().trim());
                atual.setLength(0);
            } else {
                atual.append(c);
            }
        }
        campos.add(atual.toString().trim());
        return campos;
    }

    private Map<String, Integer> mapearColunasCabecalho(List<String> cabecalhos) {
        Map<String, Integer> mapa = new HashMap<>();
        for (int i = 0; i < cabecalhos.size(); i++) {
            String chave = normalizarChave(cabecalhos.get(i));
            if (chave.isEmpty()) continue;

            if (!mapa.containsKey("matricula") && (chave.equals("matricula") || chave.startsWith("matricula") || chave.equals("mat"))) {
                mapa.put("matricula", i);
            } else if (!mapa.containsKey("nome") && (chave.equals("nome") || chave.contains("nome completo") || chave.equals("servidor"))) {
                mapa.put("nome", i);
            } else if (!mapa.containsKey("email") && (chave.contains("email") || chave.contains("e mail"))) {
                mapa.put("email", i);
            } else if (!mapa.containsKey("telefone") && (chave.contains("telefone") || chave.contains("celular") || chave.contains("contato") || chave.contains("fone") || chave.contains("whatsapp"))) {
                mapa.put("telefone", i);
            } else if (!mapa.containsKey("cargo") && (chave.contains("cargo") || chave.contains("funcao"))) {
                mapa.put("cargo", i);
            } else if (!mapa.containsKey("lotacao") && (chave.contains("lotacao") || chave.contains("setor") || chave.contains("unidade"))) {
                mapa.put("lotacao", i);
            } else if (!mapa.containsKey("dataAdmissao") && (chave.contains("admissao") || chave.contains("posse") || chave.equals("data"))) {
                mapa.put("dataAdmissao", i);
            } else if (!mapa.containsKey("operadorRaioX") && (chave.contains("raio") || chave.contains("radioativ"))) {
                mapa.put("operadorRaioX", i);
            }
        }
        return mapa;
    }

    private boolean linhaTotalmenteVazia(List<String> valores) {
        for (String v : valores) {
            if (v != null && !v.trim().isEmpty()) return false;
        }
        return true;
    }

    private String valorColuna(List<String> valores, Integer indice) {
        if (indice == null || indice < 0 || indice >= valores.size()) return "";
        String v = valores.get(indice);
        return v != null ? v : "";
    }

    private String formatarMatricula(String raw) {
        if (raw == null) return null;
        String digitos = raw.replaceAll("\\D", "");
        if (digitos.length() != 7) {
            return null;
        }
        return digitos.substring(0, 3) + "." + digitos.substring(3, 6) + "-" + digitos.substring(6);
    }

    private String formatarTelefone(String raw) {
        if (raw == null) return null;
        String digitos = raw.replaceAll("\\D", "");
        if (digitos.length() == 11) {
            return "(" + digitos.substring(0, 2) + ") " + digitos.substring(2, 7) + "-" + digitos.substring(7);
        }
        if (digitos.length() == 10) {
            return "(" + digitos.substring(0, 2) + ") " + digitos.substring(2, 6) + "-" + digitos.substring(6);
        }
        return null;
    }

    private LocalDate parsearData(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String texto = raw.trim();
        // Se vier com hora ISO (ex: 2020-03-15T00:00:00)
        if (texto.length() >= 10 && texto.charAt(4) == '-' && texto.charAt(7) == '-') {
            texto = texto.substring(0, 10);
        }
        for (DateTimeFormatter fmt : FORMATOS_DATA) {
            try {
                return LocalDate.parse(texto, fmt);
            } catch (DateTimeParseException ignored) {
                // Tenta próximo formato
            }
        }
        return null;
    }

    private Boolean parsearBooleano(String raw) {
        String chave = normalizarChave(raw);
        return switch (chave) {
            case "sim", "s", "true", "1", "x", "yes", "verdadeiro" -> true;
            case "nao", "n", "false", "0", "no", "falso", "" -> false;
            default -> null;
        };
    }

    private static String normalizarChave(String texto) {
        if (texto == null) return "";
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return semAcento.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
    }
}
