package br.gov.pb.seplag.controleferias.controller;

import br.gov.pb.seplag.controleferias.domain.AnexoSolicitacaoFerias;
import br.gov.pb.seplag.controleferias.domain.ModalidadeFerias;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.domain.Usuario;
import br.gov.pb.seplag.controleferias.dto.CoberturaSetorResponse;
import br.gov.pb.seplag.controleferias.dto.InterrupcaoFeriasRequest;
import br.gov.pb.seplag.controleferias.dto.SolicitacaoFeriasRequest;
import br.gov.pb.seplag.controleferias.dto.SolicitacaoFeriasResponse;
import br.gov.pb.seplag.controleferias.dto.SolicitacaoFeriasUpdateRequest;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.UsuarioRepository;
import br.gov.pb.seplag.controleferias.service.AnexoAutorizacaoService;
import br.gov.pb.seplag.controleferias.service.CoberturaSetorService;
import br.gov.pb.seplag.controleferias.service.EscopoAcessoService;
import br.gov.pb.seplag.controleferias.service.FeriasService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1") // Ajustado para aceitar tanto /periodos quanto /solicitacoes de forma limpa
@RequiredArgsConstructor
public class FeriasController {

    private final FeriasService feriasService;
    private final AnexoAutorizacaoService anexoAutorizacaoService;
    private final EscopoAcessoService escopoAcessoService;
    private final CoberturaSetorService coberturaSetorService;
    private final UsuarioRepository usuarioRepository;
    private final ServidorRepository servidorRepository;

    // Rota: POST http://localhost:8080/api/v1/periodos/{periodoId}/solicitacoes
    @PostMapping("/periodos/{periodoId}/solicitacoes")
    public ResponseEntity<?> solicitarFerias(
            @PathVariable Long periodoId,
            @Valid @RequestBody SolicitacaoFeriasRequest request) {

        escopoAcessoService.validarAcessoPeriodoPorId(periodoId);

        try {
            var contextoOpt = escopoAcessoService.obterContextoAtual();
            boolean ehServidorComum = contextoOpt.map(EscopoAcessoService.ContextoUsuario::isServidor).orElse(false);

            if (ehServidorComum && request.modalidade() == ModalidadeFerias.INDENIZACAO) {
                return ResponseEntity.badRequest().body(
                        "Servidores não podem lançar indenização pecuniária pelo portal. Solicite via RH/CGGP."
                );
            }

            SolicitacaoFerias novaSolicitacao = new SolicitacaoFerias();
            novaSolicitacao.setModalidade(ehServidorComum ? ModalidadeFerias.GOZO : request.modalidade());
            novaSolicitacao.setDataInicioGozo(request.dataInicioGozo());
            novaSolicitacao.setDiasSolicitados(request.diasSolicitados());
            novaSolicitacao.setAbonoPecuniario(request.abonoPecuniario() != null ? request.abonoPecuniario() : false);

            String pbdocInformado = request.numeroPbdoc();
            if (ehServidorComum && (pbdocInformado == null || pbdocInformado.isBlank())) {
                pbdocInformado = "SOLIC-PORTAL";
            }
            novaSolicitacao.setNumeroPbdoc(pbdocInformado);

            String chefeInformado = request.chefeImediato();
            // Se o próprio perfil CHEFIA estiver lançando e não digitou outro nome, preenche automaticamente com ele
            if ((chefeInformado == null || chefeInformado.isBlank())
                    && contextoOpt.map(EscopoAcessoService.ContextoUsuario::isChefia).orElse(false)) {
                chefeInformado = contextoOpt.get().nomeExibicao();
            }
            novaSolicitacao.setChefeImediato(chefeInformado);

            boolean modoRetroativo = !ehServidorComum && Boolean.TRUE.equals(request.isRetroativo());
            boolean permitirBypassFifo = !ehServidorComum && Boolean.TRUE.equals(request.ignorarOrdemFifo());

            SolicitacaoFerias solicitacaoSalva = feriasService.solicitarFracionamento(
                    periodoId,
                    novaSolicitacao,
                    modoRetroativo,
                    permitirBypassFifo
            );

            SolicitacaoFeriasResponse response = new SolicitacaoFeriasResponse(solicitacaoSalva);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
        }
    }

    // Rota: GET http://localhost:8080/api/v1/periodos/{periodoId}/solicitacoes
    @GetMapping("/periodos/{periodoId}/solicitacoes")
    public ResponseEntity<List<SolicitacaoFeriasResponse>> listarSolicitacoes(@PathVariable Long periodoId) {
        escopoAcessoService.validarAcessoPeriodoPorId(periodoId);

        List<SolicitacaoFerias> solicitacoes = feriasService.listarPorPeriodo(periodoId);
        List<SolicitacaoFeriasResponse> responseList = solicitacoes.stream()
                .map(SolicitacaoFeriasResponse::new)
                .toList();

        return ResponseEntity.ok(responseList);
    }

    public record AprovacaoLoteRequest(List<Long> solicitacaoIds) {}

    // Rota para APROVAR EM LOTE solicitações pendentes
    // Rota: PUT http://localhost:8080/api/v1/solicitacoes/aprovar-lote
    @PutMapping("/solicitacoes/aprovar-lote")
    public ResponseEntity<?> aprovarEmLote(@RequestBody AprovacaoLoteRequest request) {
        if (request != null && request.solicitacaoIds() != null) {
            escopoAcessoService.validarAcessoSolicitacoesEmLote(request.solicitacaoIds());
        }
        try {
            int aprovadas = feriasService.aprovarEmLote(
                    request != null ? request.solicitacaoIds() : null
            );
            return ResponseEntity.ok(Map.of("aprovadas", aprovadas));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    // Rota para EDITAR uma solicitação ainda pendente de aprovação
    // Rota: PUT http://localhost:8080/api/v1/solicitacoes/{id}
    @PutMapping("/solicitacoes/{id}")
    public ResponseEntity<?> editarPendente(
            @PathVariable Long id,
            @Valid @RequestBody SolicitacaoFeriasUpdateRequest request) {
        escopoAcessoService.validarAcessoSolicitacaoPorId(id);
        SolicitacaoFerias atualizada = feriasService.editarPendente(id, request);
        return ResponseEntity.ok(new SolicitacaoFeriasResponse(atualizada));
    }

    // Rota para APROVAR a solicitação de férias
    // Rota: PUT http://localhost:8080/api/v1/solicitacoes/{id}/aprovar
    @PutMapping("/solicitacoes/{id}/aprovar")
    public ResponseEntity<?> aprovar(@PathVariable Long id) {
        escopoAcessoService.validarAcessoSolicitacaoPorId(id);
        try {
            feriasService.aprovar(id);
            return ResponseEntity.ok().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // Rota para REJEITAR a solicitação de férias (devolvendo o saldo ao servidor)
    // Rota: PUT http://localhost:8080/api/v1/solicitacoes/{id}/rejeitar
    @PutMapping("/solicitacoes/{id}/rejeitar")
    public ResponseEntity<?> rejeitar(@PathVariable Long id) {
        escopoAcessoService.validarAcessoSolicitacaoPorId(id);
        try {
            feriasService.rejeitar(id);
            return ResponseEntity.ok().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // Rota para LISTAR solicitações no escopo do usuário autenticado (LGPD)
    // Rota: GET http://localhost:8080/api/v1/solicitacoes
    @GetMapping("/solicitacoes")
    public ResponseEntity<List<SolicitacaoFeriasResponse>> listarTodasGerais() {
        List<SolicitacaoFerias> todas = escopoAcessoService.filtrarSolicitacoes(feriasService.listarTodasGerais());

        List<SolicitacaoFeriasResponse> responseList = todas.stream()
                .map(SolicitacaoFeriasResponse::new)
                .toList();

        return ResponseEntity.ok(responseList);
    }

    // Rota: GET http://localhost:8080/api/v1/alertas-risco
    @GetMapping("/alertas-risco")
    public ResponseEntity<List<br.gov.pb.seplag.controleferias.dto.AlertaFeriasDTO>> listarAlertasRisco() {
        return ResponseEntity.ok(escopoAcessoService.filtrarAlertas(feriasService.gerarRelatorioDeRisco()));
    }

    // Rota: GET http://localhost:8080/api/v1/chefias-sugeridas?lotacao=...
    // Sugere automaticamente o Chefe Imediato da unidade sem gerar burocracia de digitação:
    // 1) Usuário logado (se CHEFIA da unidade), 2) Usuários ativos com perfil CHEFIA na unidade,
    // 3) Chefes imediatos já registrados em solicitações anteriores da mesma unidade (mais recentes primeiro).
    @GetMapping("/chefias-sugeridas")
    public ResponseEntity<List<String>> sugerirChefiasPorLotacao(
            @RequestParam(required = false) String lotacao) {
        String setorAlvo = lotacao != null ? lotacao.trim() : "";
        Set<String> sugestoes = new LinkedHashSet<>();

        var ctxOpt = escopoAcessoService.obterContextoAtual();
        if (ctxOpt.isPresent()) {
            var ctx = ctxOpt.get();
            if (ctx.isChefia() && ctx.nomeExibicao() != null && !ctx.nomeExibicao().isBlank()) {
                if (setorAlvo.isEmpty() || (ctx.lotacao() != null && ctx.lotacao().trim().equalsIgnoreCase(setorAlvo))) {
                    sugestoes.add(ctx.nomeExibicao().trim().toUpperCase());
                }
            }
        }

        if (!setorAlvo.isEmpty()) {
            // Usuários com perfil CHEFIA ativos vinculados a servidores da mesma lotação
            List<Usuario> usuariosChefia = usuarioRepository.findAll().stream()
                    .filter(u -> u.getRole() == UserRole.CHEFIA && !Boolean.FALSE.equals(u.getAtivo()))
                    .toList();
            for (Usuario u : usuariosChefia) {
                if (u.getLogin() == null || u.getLogin().isBlank()) continue;
                servidorRepository.findByMatricula(u.getLogin().trim()).ifPresent(srv -> {
                    if (srv.getLotacao() != null
                            && srv.getLotacao().trim().equalsIgnoreCase(setorAlvo)
                            && srv.getNome() != null
                            && !srv.getNome().isBlank()) {
                        sugestoes.add(srv.getNome().trim().toUpperCase());
                    }
                });
            }

            // Chefes imediatos já utilizados anteriormente em solicitações do mesmo setor (mais recentes primeiro)
            feriasService.listarTodasGerais().stream()
                    .filter(s -> s.getChefeImediato() != null && !s.getChefeImediato().isBlank())
                    .filter(s -> s.getPeriodoAquisitivo() != null && s.getPeriodoAquisitivo().getServidor() != null)
                    .filter(s -> {
                        Servidor srv = s.getPeriodoAquisitivo().getServidor();
                        return srv.getLotacao() != null && srv.getLotacao().trim().equalsIgnoreCase(setorAlvo);
                    })
                    .sorted(Comparator.comparing(SolicitacaoFerias::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                    .map(s -> s.getChefeImediato().trim().toUpperCase())
                    .forEach(sugestoes::add);
        }

        return ResponseEntity.ok(List.copyOf(sugestoes));
    }

    // Rota: GET http://localhost:8080/api/v1/cobertura-setor/simular
    // Simula em tempo real o impacto na cobertura do setor (Portaria SEPLAG nº 052/2022, Art. 4º, §1º; LGPD-safe)
    @GetMapping("/cobertura-setor/simular")
    public ResponseEntity<CoberturaSetorResponse> simularCoberturaSetor(
            @RequestParam Long servidorId,
            @RequestParam LocalDate dataInicio,
            @RequestParam int dias,
            @RequestParam(required = false) Long excluirSolicitacaoId,
            @RequestParam(required = false) LocalDate limiteLegal) {
        return ResponseEntity.ok(
                coberturaSetorService.simularCobertura(
                        servidorId,
                        dataInicio,
                        dias,
                        excluirSolicitacaoId,
                        limiteLegal
                )
        );
    }

    // Rota para INTERROMPER a solicitação de férias (Art. 81)
    // Rota: PUT http://localhost:8080/api/v1/solicitacoes/{id}/interromper
    @PutMapping("/solicitacoes/{id}/interromper")
    public ResponseEntity<?> interromper(
            @PathVariable Long id,
            @RequestBody(required = false) InterrupcaoFeriasRequest request) {
        escopoAcessoService.validarAcessoSolicitacaoPorId(id);
        try {
            String motivoConsolidado = request != null ? request.motivoInterrupcao() : null;
            if (request != null && request.hipoteseLegal() != null && !request.hipoteseLegal().isBlank()) {
                String prefixo = "[Art. 81 — " + request.hipoteseLegal().trim();
                if (request.autoridadeDeclarante() != null && !request.autoridadeDeclarante().isBlank()) {
                    prefixo += " | Autoridade: " + request.autoridadeDeclarante().trim();
                }
                prefixo += "]";
                if (motivoConsolidado == null || motivoConsolidado.isBlank()) {
                    motivoConsolidado = prefixo;
                } else if (!motivoConsolidado.trim().startsWith("[Art. 81")) {
                    motivoConsolidado = prefixo + " " + motivoConsolidado.trim();
                }
            }

            SolicitacaoFerias interrompida = feriasService.interromper(
                    id,
                    request != null ? request.dataInterrupcao() : null,
                    motivoConsolidado,
                    request != null ? request.pbdocInterrupcao() : null
            );
            return ResponseEntity.ok(new SolicitacaoFeriasResponse(interrompida));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // Rota para ANEXAR documento PDF de autorização das férias
    // Rota: POST http://localhost:8080/api/v1/solicitacoes/{id}/anexo-autorizacao
    @PostMapping(value = "/solicitacoes/{id}/anexo-autorizacao", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> anexarAutorizacaoPdf(
            @PathVariable Long id,
            @RequestParam("arquivo") MultipartFile arquivo) {
        escopoAcessoService.validarAcessoSolicitacaoPorId(id);
        try {
            AnexoSolicitacaoFerias salvo = anexoAutorizacaoService.salvarAnexoPdf(id, arquivo);
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                    "nomeArquivo", salvo.getNomeArquivo(),
                    "tamanhoBytes", salvo.getTamanhoBytes(),
                    "contentType", salvo.getContentType()
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    // Rota para VISUALIZAR/BAIXAR documento PDF de autorização das férias
    // Rota: GET http://localhost:8080/api/v1/solicitacoes/{id}/anexo-autorizacao
    @GetMapping("/solicitacoes/{id}/anexo-autorizacao")
    public ResponseEntity<?> baixarAutorizacaoPdf(@PathVariable Long id) {
        escopoAcessoService.validarAcessoSolicitacaoPorId(id);
        try {
            AnexoSolicitacaoFerias anexo = anexoAutorizacaoService.buscarPorSolicitacao(id);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDisposition(
                    ContentDisposition.inline()
                            .filename(anexo.getNomeArquivo(), StandardCharsets.UTF_8)
                            .build()
            );
            headers.add("X-Content-Type-Options", "nosniff");

            return new ResponseEntity<>(anexo.getConteudo(), headers, HttpStatus.OK);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", e.getMessage()));
        }
    }
}