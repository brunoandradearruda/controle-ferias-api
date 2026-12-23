package br.gov.pb.seplag.controleferias.controller;

import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.dto.AfastamentoResponse;
import br.gov.pb.seplag.controleferias.dto.ImportacaoCodataConfirmRequest;
import br.gov.pb.seplag.controleferias.dto.ImportacaoCodataConfirmResponse;
import br.gov.pb.seplag.controleferias.dto.ImportacaoCodataPreviewResponse;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresConfirmRequest;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresConfirmResponse;
import br.gov.pb.seplag.controleferias.dto.ImportacaoServidoresPreviewResponse;
import br.gov.pb.seplag.controleferias.dto.PeriodoAquisitivoDTO;
import br.gov.pb.seplag.controleferias.dto.PeriodoAquisitivoResponse;
import br.gov.pb.seplag.controleferias.dto.ServidorCreateRequest;
import br.gov.pb.seplag.controleferias.dto.ServidorUpdateRequest;
import br.gov.pb.seplag.controleferias.repository.AfastamentoRepository;
import br.gov.pb.seplag.controleferias.service.AuditoriaService;
import br.gov.pb.seplag.controleferias.service.EscopoAcessoService;
import br.gov.pb.seplag.controleferias.service.ImportacaoServidoresService;
import br.gov.pb.seplag.controleferias.service.ImportadorFichaCodataService;
import br.gov.pb.seplag.controleferias.service.PeriodoAquisitivoService;
import br.gov.pb.seplag.controleferias.service.ServidorService;
import br.gov.pb.seplag.controleferias.service.CalculadoraPeriodoService;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/v1/servidores")
@RequiredArgsConstructor
public class ServidorController {

    private final ServidorService servidorService;
    private final PeriodoAquisitivoService periodoAquisitivoService;

    // ---> NOVAS INJEÇÕES PARA O MOTOR DE CÁLCULO <---
    private final ServidorRepository servidorRepository;
    private final CalculadoraPeriodoService calculadoraPeriodoService;
    private final AfastamentoRepository afastamentoRepository;
    private final AuditoriaService auditoriaService;
    private final EscopoAcessoService escopoAcessoService;
    private final ImportadorFichaCodataService importadorFichaCodataService;
    private final ImportacaoServidoresService importacaoServidoresService;

    @Value("${app.dev.enable-dev-endpoints:false}")
    private boolean devEndpointsEnabled;

    // DTO rápido criado aqui mesmo para receber o texto do motivo do Front-end
    public record MotivoRequest(String motivo) {

    }

    // ==============================================================================
    // ---> ROTA: CADASTRAR (Com DTO validado e trava contra mass-assignment)     <--
    // ==============================================================================
    @PostMapping
    public ResponseEntity<?> cadastrar(@Valid @RequestBody ServidorCreateRequest request) {
        String matriculaNormalizada = request.matricula().trim();

        // Verifica se a matrícula já existe no banco
        if (servidorRepository.existsByMatricula(matriculaNormalizada)) {
            return ResponseEntity.badRequest().body(Map.of("message", "Operação negada: Já existe um servidor com esta matrícula no sistema."));
        }

        Servidor servidor = new Servidor();
        servidor.setMatricula(matriculaNormalizada);
        servidor.setNome(request.nome().trim().toUpperCase());
        servidor.setEmail(normalizarEmail(request.email()));
        servidor.setTelefone(normalizarTelefone(request.telefone()));
        servidor.setCargo(request.cargo().trim().toUpperCase());
        servidor.setLotacao(request.lotacao().trim());
        servidor.setDataAdmissao(request.dataAdmissao());
        servidor.setOperadorRaioX(Boolean.TRUE.equals(request.operadorRaioX()));
        servidor.setAtivo(true);

        Servidor novoServidor = servidorService.cadastrar(servidor);
        return ResponseEntity.status(HttpStatus.CREATED).body(novoServidor);
    }

    // Rota para LISTAR servidores no escopo do usuário autenticado (LGPD)
    @GetMapping
    public ResponseEntity<List<Servidor>> listar() {
        return ResponseEntity.ok(escopoAcessoService.filtrarServidores(servidorService.listarTodos()));
    }

    // ---> ROTA ATUALIZADA: Agora recebe o MotivoRequest <---
    @PutMapping("/{id}/inativar")
    public ResponseEntity<Void> inativar(@PathVariable Long id, @RequestBody MotivoRequest request) {
        // Passa o ID e o motivo para o Service
        servidorService.inativarServidor(id, request.motivo());
        return ResponseEntity.ok().build();
    }

    // Rota para REATIVAR
    @PutMapping("/{id}/reativar")
    public ResponseEntity<Void> reativar(@PathVariable Long id) {
        servidorService.reativarServidor(id);
        return ResponseEntity.ok().build();
    }

    // DTO para receber o ano do Front-end
    public record PeriodoAcumuladoRequest(
            @Min(value = 1990, message = "Ano de referência inválido.")
            @Max(value = 2100, message = "Ano de referência inválido.")
            int anoReferencia
    ) {}

    // ---> NOVA ROTA: Adicionar Férias Acumuladas <---
    @PostMapping("/{id}/periodos-acumulados")
    public ResponseEntity<Void> adicionarFériasAtrasadas(
            @PathVariable Long id,
            @Valid @RequestBody PeriodoAcumuladoRequest request) {

        servidorService.adicionarPeriodoAcumulado(id, request.anoReferencia());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    // ==============================================================================
    // ---> ROTA: Buscar períodos já registrados do servidor (DTO seguro)         <--
    // ==============================================================================
    @GetMapping("/{id}/periodos")
    public ResponseEntity<List<PeriodoAquisitivoResponse>> listarPeriodosDoServidor(@PathVariable Long id) {
        escopoAcessoService.validarAcessoServidorPorId(id);
        return ResponseEntity.ok(periodoAquisitivoService.listarPorServidor(id));
    }

    // ENDPOINT TEMPORÁRIO PARA TESTES E SIMULAÇÕES — bloqueado quando app.dev.enable-dev-endpoints=false
    @PostMapping("/{id}/mock-historico")
    public ResponseEntity<String> gerarHistoricoMock(
            @PathVariable Long id,
            @RequestParam int anoInicio,
            @RequestParam int anoFim) {

        if (!devEndpointsEnabled) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Endpoint indisponível neste ambiente.");
        }

        // Aqui chamamos o serviço para criar a massa de dados
        servidorService.gerarHistoricoGozadoSimulado(id, anoInicio, anoFim);

        return ResponseEntity.ok("✅ Histórico de " + anoInicio + " até " + anoFim + " gerado com sucesso!");
    }

    // ==============================================================================
    // ---> ROTAS E DTO: AFASTAMENTOS (Faltas, Licenças, Suspensões)              <--
    // ==============================================================================

    // DTO para receber os dados do Afastamento do React
    public record AfastamentoRequest(
            @NotNull(message = "O tipo de afastamento é obrigatório.")
            br.gov.pb.seplag.controleferias.domain.TipoAfastamento tipo,
            @NotNull(message = "A data de início é obrigatória.")
            java.time.LocalDate dataInicio,
            @NotNull(message = "A data de fim é obrigatória.")
            java.time.LocalDate dataFim,
            String numeroPbdoc,
            String justificativa
    ) {}

    // Rota para registrar o afastamento e recalcular as férias
    @PostMapping("/{id}/afastamentos")
    public ResponseEntity<?> registrarAfastamento(
            @PathVariable Long id,
            @Valid @RequestBody AfastamentoRequest request) {
        try {
            var salvo = servidorService.registrarAfastamento(
                    id,
                    request.tipo(),
                    request.dataInicio(),
                    request.dataFim(),
                    request.numeroPbdoc(),
                    request.justificativa()
            );
            return ResponseEntity.status(HttpStatus.CREATED).body(new AfastamentoResponse(salvo));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    // Rota para listar afastamentos registrados do servidor (usado no Dossiê Funcional)
    @GetMapping("/{id}/afastamentos")
    public ResponseEntity<List<AfastamentoResponse>> listarAfastamentosDoServidor(@PathVariable Long id) {
        escopoAcessoService.validarAcessoServidorPorId(id);
        List<AfastamentoResponse> lista = afastamentoRepository.findByServidorId(id).stream()
                .map(AfastamentoResponse::new)
                .toList();
        return ResponseEntity.ok(lista);
    }

    public record RemanejamentoLoteRequest(
            @NotEmpty(message = "Selecione ao menos um servidor para remanejamento.")
            List<Long> servidorIds,
            @NotBlank(message = "Informe a nova lotação de destino.")
            String novaLotacao
    ) {}

    @PutMapping("/remanejar-lote")
    public ResponseEntity<?> remanejarEmLote(@Valid @RequestBody RemanejamentoLoteRequest request) {
        try {
            int atualizados = servidorService.remanejarEmLote(
                    request != null ? request.servidorIds() : null,
                    request != null ? request.novaLotacao() : null
            );
            return ResponseEntity.ok(Map.of(
                    "atualizados", atualizados,
                    "novaLotacao", request.novaLotacao().trim()
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    // ==============================================================================
    // ---> ROTA: ATUALIZAR (Com DTO validado e trava para não duplicar matrícula) <--
    // ==============================================================================
    @PutMapping("/{id}")
    public ResponseEntity<?> atualizarServidor(@PathVariable Long id, @Valid @RequestBody ServidorUpdateRequest dadosAtualizados) {
        String matriculaNormalizada = dadosAtualizados.matricula().trim();

        // Verifica se a matrícula informada já pertence a OUTRO servidor (ignorando o ID atual)
        if (servidorRepository.existsByMatriculaAndIdNot(matriculaNormalizada, id)) {
            return ResponseEntity.badRequest().body(Map.of("message", "Operação negada: Esta matrícula já pertence a outro servidor."));
        }

        return servidorRepository.findById(id)
                .map(servidorExistente -> {
                    // Atualiza apenas os campos cadastrais permitidos (previne mass-assignment)
                    servidorExistente.setNome(dadosAtualizados.nome().trim().toUpperCase());
                    servidorExistente.setEmail(normalizarEmail(dadosAtualizados.email()));
                    servidorExistente.setTelefone(normalizarTelefone(dadosAtualizados.telefone()));
                    servidorExistente.setMatricula(matriculaNormalizada);
                    servidorExistente.setCargo(dadosAtualizados.cargo().trim().toUpperCase());
                    servidorExistente.setLotacao(dadosAtualizados.lotacao().trim());
                    if (dadosAtualizados.operadorRaioX() != null) {
                        servidorExistente.setOperadorRaioX(dadosAtualizados.operadorRaioX());
                    }

                    // Salva no banco de dados
                    Servidor servidorSalvo = servidorRepository.save(servidorExistente);
                    auditoriaService.registrar(
                            "SERVIDOR",
                            "ATUALIZAR_SERVIDOR",
                            "Servidor",
                            servidorSalvo.getId(),
                            String.format("Cadastro atualizado: %s (MAT %s)", servidorSalvo.getNome(), servidorSalvo.getMatricula()),
                            String.format("Lotação: %s | Cargo: %s | E-mail: %s | Telefone: %s | Raios X: %s",
                                    servidorSalvo.getLotacao(), servidorSalvo.getCargo(),
                                    servidorSalvo.getEmail() != null ? servidorSalvo.getEmail() : "-",
                                    servidorSalvo.getTelefone() != null ? servidorSalvo.getTelefone() : "-",
                                    Boolean.TRUE.equals(servidorSalvo.getOperadorRaioX()) ? "Sim" : "Não")
                    );
                    return ResponseEntity.ok(servidorSalvo);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==============================================================================
    // ---> NOVA ROTA: MOTOR DE CÁLCULO DE PERÍODOS DISPONÍVEIS                   <--
    // ==============================================================================

    @GetMapping("/{id}/periodos-disponiveis")
    public ResponseEntity<List<PeriodoAquisitivoDTO>> getPeriodosDisponiveis(@PathVariable Long id) {
        escopoAcessoService.validarAcessoServidorPorId(id);

        Servidor servidor = servidorRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Servidor não encontrado."));

        List<PeriodoAquisitivoDTO> periodos = calculadoraPeriodoService.calcularPeriodosDisponiveis(servidor);

        return ResponseEntity.ok(periodos);
    }

    // ==============================================================================
    // ---> IMPORTAÇÃO DE FICHA FUNCIONAL CODATA-PB (PDF)                         <--
    // ==============================================================================
    @PostMapping(value = "/{id}/importar-codata/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportacaoCodataPreviewResponse> previewImportacaoCodata(
            @PathVariable Long id,
            @RequestParam("arquivo") MultipartFile arquivo) {
        return ResponseEntity.ok(importadorFichaCodataService.analisarPdf(id, arquivo));
    }

    @PostMapping("/{id}/importar-codata/confirmar")
    public ResponseEntity<ImportacaoCodataConfirmResponse> confirmarImportacaoCodata(
            @PathVariable Long id,
            @Valid @RequestBody ImportacaoCodataConfirmRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(importadorFichaCodataService.confirmarImportacao(id, request));
    }

    // ==============================================================================
    // ---> IMPORTAÇÃO EM LOTE DE SERVIDORES VIA PLANILHA (.xlsx / .csv)          <--
    // ==============================================================================
    @GetMapping("/importacao-lote/modelo")
    public ResponseEntity<byte[]> baixarModeloImportacaoLote(
            @RequestParam(defaultValue = "xlsx") String formato) {
        boolean ehCsv = "csv".equalsIgnoreCase(formato);
        byte[] conteudo = ehCsv
                ? importacaoServidoresService.gerarModeloCsv()
                : importacaoServidoresService.gerarModeloXlsx();

        String nomeArquivo = ehCsv
                ? "Modelo_Importacao_Servidores_SEPLAG.csv"
                : "Modelo_Importacao_Servidores_SEPLAG.xlsx";
        MediaType mediaType = ehCsv
                ? MediaType.parseMediaType("text/csv; charset=UTF-8")
                : MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mediaType);
        headers.setContentDisposition(
                ContentDisposition.attachment().filename(nomeArquivo, StandardCharsets.UTF_8).build()
        );
        return new ResponseEntity<>(conteudo, headers, HttpStatus.OK);
    }

    @PostMapping(value = "/importacao-lote/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportacaoServidoresPreviewResponse> previewImportacaoLote(
            @RequestParam("arquivo") MultipartFile arquivo) {
        return ResponseEntity.ok(importacaoServidoresService.analisarPlanilha(arquivo));
    }

    @PostMapping("/importacao-lote/confirmar")
    public ResponseEntity<ImportacaoServidoresConfirmResponse> confirmarImportacaoLote(
            @Valid @RequestBody ImportacaoServidoresConfirmRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(importacaoServidoresService.confirmarImportacao(request));
    }

    private String normalizarEmail(String email) {
        if (email == null) {
            return null;
        }
        String trimmed = email.trim().toLowerCase();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String normalizarTelefone(String telefone) {
        if (telefone == null) {
            return null;
        }
        String trimmed = telefone.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String digitos = trimmed.replaceAll("\\D", "");
        if (digitos.length() == 11) {
            return "(" + digitos.substring(0, 2) + ") " + digitos.substring(2, 7) + "-" + digitos.substring(7);
        }
        if (digitos.length() == 10) {
            return "(" + digitos.substring(0, 2) + ") " + digitos.substring(2, 6) + "-" + digitos.substring(6);
        }
        return trimmed.length() > 20 ? trimmed.substring(0, 20) : trimmed;
    }
}