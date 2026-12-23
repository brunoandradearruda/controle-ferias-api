package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.ModalidadeFerias;
import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.dto.AlertaFeriasDTO;
import br.gov.pb.seplag.controleferias.dto.SolicitacaoFeriasUpdateRequest;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor // O Lombok cria automaticamente o construtor para injetar os repositórios
public class FeriasService {

    private final PeriodoAquisitivoRepository periodoRepository;
    private final SolicitacaoFeriasRepository solicitacaoRepository;
    private final AuditoriaService auditoriaService;

    /**
     * Regra de Negócio Central: Fracionamento de Férias, Indenização e Controle de Saldo
     */
    @Transactional
    public SolicitacaoFerias solicitarFracionamento(Long periodoId, SolicitacaoFerias novaSolicitacao, boolean isRetroativo) {
        return solicitarFracionamento(periodoId, novaSolicitacao, isRetroativo, false);
    }

    @Transactional
    public SolicitacaoFerias solicitarFracionamento(
            Long periodoId,
            SolicitacaoFerias novaSolicitacao,
            boolean isRetroativo,
            boolean ignorarOrdemFifo) {

        PeriodoAquisitivo periodo = periodoRepository.findById(periodoId)
                .orElseThrow(() -> new IllegalArgumentException("Período Aquisitivo não encontrado."));

        // Normaliza o chefe imediato anuente (opcional — Portaria SEPLAG nº 052/2022, Art. 4º, §1º)
        novaSolicitacao.setChefeImediato(normalizarChefeImediato(novaSolicitacao.getChefeImediato()));

        // Garante que a modalidade não venha nula (Fallback de segurança)
        if (novaSolicitacao.getModalidade() == null) {
            novaSolicitacao.setModalidade(ModalidadeFerias.GOZO);
        }

        if (novaSolicitacao.getDiasSolicitados() == null || novaSolicitacao.getDiasSolicitados() < 1) {
            throw new IllegalArgumentException("A quantidade de dias solicitados deve ser maior que zero.");
        }

        if (novaSolicitacao.getNumeroPbdoc() != null) {
            novaSolicitacao.setNumeroPbdoc(novaSolicitacao.getNumeroPbdoc().trim().toUpperCase());
        }

        boolean isGozo = novaSolicitacao.getModalidade() == ModalidadeFerias.GOZO;

        if (isGozo && novaSolicitacao.getDataInicioGozo() == null) {
            throw new IllegalArgumentException("A data de início do gozo é obrigatória para férias na modalidade GOZO.");
        }

        // ---> NOVA REGRA: Só bloqueia datas passadas se o modo Histórico estiver DESLIGADO e for GOZO <---
        if (isGozo && !isRetroativo && novaSolicitacao.getDataInicioGozo().isBefore(java.time.LocalDate.now())) {
            throw new IllegalArgumentException("A data de início das férias não pode ser no passado.");
        }

        Servidor servidor = periodo.getServidor();

        if (servidor != null && !Boolean.TRUE.equals(servidor.getAtivo()) && !isRetroativo) {
            throw new IllegalArgumentException(
                    "Operação Bloqueada: Não é possível agendar férias para um servidor desligado/inativo."
            );
        }

        // ========================================================================
        // ---> TRAVA FIFO (PRIORIDADE DO MAIS ANTIGO) COM EXCEÇÃO AUDITADA <---
        // ========================================================================
        boolean bypassFifoAplicado = false;
        if (servidor != null) {
            boolean possuiPeriodoPendente = periodoRepository.existsPeriodoMaisAntigoComSaldo(
                    servidor.getId(),
                    periodo.getAnoReferencia()
            );

            if (possuiPeriodoPendente) {
                if (ignorarOrdemFifo || isRetroativo) {
                    bypassFifoAplicado = true;
                } else {
                    throw new IllegalArgumentException(
                            "Operação Bloqueada: O servidor ainda possui saldo em um período aquisitivo mais antigo. " +
                                    "Zere o saldo anterior ou autorize a liberação excepcional da ordem FIFO para regularização histórica posterior."
                    );
                }
            }
        }

        // ========================================================================
        // ---> TRAVAS ESTATUTÁRIAS DE TEMPO (ART. 79) <---
        // ========================================================================
        java.time.format.DateTimeFormatter formatter = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");

        if (periodo.getDataFim() != null) {
            java.time.LocalDate dataAquisicaoDireito = periodo.getDataFim().plusDays(1);

            if (isGozo) {
                // 1. TRAVA DE ADIANTAMENTO (GOZO)
                if (novaSolicitacao.getDataInicioGozo().isBefore(dataAquisicaoDireito)) {
                    throw new IllegalArgumentException(
                            "Operação Bloqueada: O servidor não completou os 12 meses de exercício deste período. " +
                                    "O direito a estas férias só nasce em " + dataAquisicaoDireito.format(formatter) + "."
                    );
                }

                // 2. TRAVA DE LIMITE MÁXIMO DE GOZO
                java.time.LocalDate dataLimiteMaxima = periodo.getDataFim().plusMonths(24);
                if (!isRetroativo && novaSolicitacao.getDataInicioGozo().isAfter(dataLimiteMaxima)) {
                    throw new IllegalArgumentException(
                            "Operação Bloqueada: A data solicitada ultrapassa o limite legal de acumulação. " +
                                    "Os dias referentes ao período de " + periodo.getAnoReferencia() + " devem ser gozados até, no máximo, " + dataLimiteMaxima.format(formatter) + "."
                    );
                }
            } else {
                // SE FOR INDENIZAÇÃO: Valida apenas se ele já tem o direito adquirido no momento de hoje
                if (!isRetroativo && java.time.LocalDate.now().isBefore(dataAquisicaoDireito)) {
                    throw new IllegalArgumentException(
                            "Operação Bloqueada: Não é possível indenizar um período que ainda não foi integralmente adquirido. " +
                                    "A aquisição completa ocorrerá apenas em " + dataAquisicaoDireito.format(formatter) + "."
                    );
                }
            }

        } else {
            // FALLBACK: Se o período for legado e não possuir dataFim no banco (Apenas para GOZO)
            if (isGozo && novaSolicitacao.getDataInicioGozo().getYear() < periodo.getAnoReferencia()) {
                throw new IllegalArgumentException(
                        "Operação Bloqueada: Não é possível antecipar as férias. " +
                                "O período de " + periodo.getAnoReferencia() + " só pode ser usufruído a partir do ano de " + periodo.getAnoReferencia() + "."
                );
            }
        }
        // ========================================================================

        // ---> PREVENÇÃO DE CHOQUE DE DATAS (APENAS PARA GOZO) <---
        if (isGozo && servidor != null) {
            java.time.LocalDate novaDataInicio = novaSolicitacao.getDataInicioGozo();
            java.time.LocalDate novaDataFim = novaDataInicio.plusDays(novaSolicitacao.getDiasSolicitados() - 1);

            List<String> statusIgnorados = List.of("REJEITADA", "INTERROMPIDA");

            List<SolicitacaoFerias> feriasAtivas = solicitacaoRepository
                    .findByPeriodoAquisitivoServidorIdAndStatusNotIn(servidor.getId(), statusIgnorados);

            for (SolicitacaoFerias feriasAntiga : feriasAtivas) {
                // Pula a validação se as férias antigas cadastradas também foram de indenização (pois não têm data de início)
                if (feriasAntiga.getModalidade() == ModalidadeFerias.INDENIZACAO) {
                    continue;
                }

                java.time.LocalDate inicioAntiga = feriasAntiga.getDataInicioGozo();
                java.time.LocalDate fimAntiga = inicioAntiga.plusDays(feriasAntiga.getDiasSolicitados() - 1);

                if (!novaDataInicio.isAfter(fimAntiga) && !novaDataFim.isBefore(inicioAntiga)) {
                    throw new IllegalArgumentException(
                            String.format("Choque de datas: O servidor já possui férias registradas neste período (de %s a %s).",
                                    inicioAntiga.format(formatter),
                                    fimAntiga.format(formatter))
                    );
                }
            }
        }

        // ---> ART. 80 (RAIOS X) <---
        if (servidor != null && Boolean.TRUE.equals(servidor.getOperadorRaioX())) {
            if (novaSolicitacao.getDiasSolicitados() != 20) {
                throw new IllegalArgumentException(
                        "Pelo Art. 80 do Estatuto, servidores que operam Raios X devem gozar/indenizar obrigatoriamente 20 dias por semestre."
                );
            }
            if (Boolean.TRUE.equals(novaSolicitacao.getAbonoPecuniario())) {
                throw new IllegalArgumentException(
                        "Operadores de Raios X (Art. 80) não podem converter férias em abono pecuniário de 1/3."
                );
            }
        }

        // Verifica se há saldo suficiente
        if (novaSolicitacao.getDiasSolicitados() > periodo.getSaldoDias()) {
            throw new IllegalArgumentException(
                    "Saldo insuficiente. Dias solicitados: " + novaSolicitacao.getDiasSolicitados() +
                            ", Saldo atual: " + periodo.getSaldoDias()
            );
        }

        // Subtrai os dias solicitados do saldo atual
        periodo.setSaldoDias(periodo.getSaldoDias() - novaSolicitacao.getDiasSolicitados());

        novaSolicitacao.setPeriodoAquisitivo(periodo);

        // Abono pecuniário (1/3) só se aplica à modalidade GOZO
        if (!isGozo || novaSolicitacao.getAbonoPecuniario() == null) {
            novaSolicitacao.setAbonoPecuniario(false);
        }

        // ---> NOVA REGRA DE STATUS <---
        // Indenização também já cai como concluída/aprovada na linha do tempo
        if (isRetroativo || !isGozo) {
            novaSolicitacao.setStatus("APROVADA");
        } else {
            novaSolicitacao.setStatus("PENDENTE_CHEFIA"); // Dia a dia vai pra chefia
        }

        periodoRepository.save(periodo);
        SolicitacaoFerias salva = solicitacaoRepository.save(novaSolicitacao);

        String nomeSrv = periodo.getServidor() != null ? periodo.getServidor().getNome() : "Servidor";
        String matSrv = periodo.getServidor() != null ? periodo.getServidor().getMatricula() : "-";
        String notaFifo = bypassFifoAplicado
                ? (isRetroativo
                    ? " | Exceção FIFO: lançamento histórico fora de ordem"
                    : " | Exceção FIFO: autorizada (períodos anteriores pendentes de regularização)")
                : "";
        registrarAuditoria(
                "FERIAS",
                isRetroativo ? "REGISTRAR_HISTORICO_FERIAS" : "CRIAR_SOLICITACAO",
                "SolicitacaoFerias",
                salva.getId(),
                String.format("%s de %dd (%s) para %s (MAT %s)",
                        isRetroativo ? "Registro histórico" : "Agendamento",
                        salva.getDiasSolicitados(),
                        salva.getModalidade(),
                        nomeSrv,
                        matSrv),
                String.format("Ref: %d | Início: %s | PBDOC: %s | Chefia: %s | Status: %s%s",
                        periodo.getAnoReferencia(),
                        salva.getDataInicioGozo() != null ? salva.getDataInicioGozo() : "N/A",
                        salva.getNumeroPbdoc() != null ? salva.getNumeroPbdoc() : "-",
                        salva.getChefeImediato() != null ? salva.getChefeImediato() : "-",
                        salva.getStatus(),
                        notaFifo)
        );

        return salva;
    }

    /**
     * Busca o histórico de solicitações de um período específico
     */
    public List<SolicitacaoFerias> listarPorPeriodo(Long periodoId) {
        return solicitacaoRepository.findByPeriodoAquisitivoId(periodoId);
    }

    /**
     * Regra de Negócio: Aprovação da Chefia
     */
    @Transactional
    public void aprovar(Long id) {
        SolicitacaoFerias solicitacao = solicitacaoRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Solicitação não encontrada."));

        String statusAtual = solicitacao.getStatus();
        if (!"PENDENTE_CHEFIA".equals(statusAtual) && !"PENDENTE".equals(statusAtual)) {
            throw new IllegalArgumentException(
                    "Apenas solicitações pendentes podem ser aprovadas. Status atual: " + statusAtual
            );
        }

        solicitacao.setStatus("APROVADA");
        solicitacaoRepository.save(solicitacao);

        registrarAuditoria(
                "FERIAS",
                "APROVAR_SOLICITACAO",
                "SolicitacaoFerias",
                solicitacao.getId(),
                descreverSolicitacao("Aprovada solicitação", solicitacao),
                "PBDOC: " + (solicitacao.getNumeroPbdoc() != null ? solicitacao.getNumeroPbdoc() : "-")
        );
    }

    /**
     * Regra de Negócio: Aprovação em Lote de solicitações pendentes (transacional)
     */
    @Transactional
    public int aprovarEmLote(List<Long> solicitacaoIds) {
        if (solicitacaoIds == null || solicitacaoIds.isEmpty()) {
            throw new IllegalArgumentException("Selecione ao menos uma solicitação pendente para aprovar.");
        }

        List<SolicitacaoFerias> solicitacoes = solicitacaoRepository.findAllById(solicitacaoIds);
        if (solicitacoes.isEmpty()) {
            throw new IllegalArgumentException("Nenhuma solicitação válida encontrada para aprovação.");
        }

        for (SolicitacaoFerias sol : solicitacoes) {
            String statusAtual = sol.getStatus();
            if (!"PENDENTE_CHEFIA".equals(statusAtual) && !"PENDENTE".equals(statusAtual)) {
                throw new IllegalArgumentException(
                        "A solicitação #" + sol.getId() + " não está pendente (status atual: " + statusAtual + ")."
                );
            }
            sol.setStatus("APROVADA");
        }

        solicitacaoRepository.saveAll(solicitacoes);

        registrarAuditoria(
                "FERIAS",
                "APROVAR_LOTE",
                "SolicitacaoFerias",
                null,
                "Aprovação em lote de " + solicitacoes.size() + " solicitação(ões) de férias",
                "IDs aprovados: " + solicitacoes.stream().map(s -> String.valueOf(s.getId())).toList()
        );
        return solicitacoes.size();
    }

    /**
     * Regra de Negócio: Rejeição da Chefia (Com devolução automática do saldo de dias)
     */
    @Transactional
    public void rejeitar(Long id) {
        SolicitacaoFerias solicitacao = solicitacaoRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Solicitação não encontrada."));

        String statusAtual = solicitacao.getStatus();
        if (!"PENDENTE_CHEFIA".equals(statusAtual) && !"PENDENTE".equals(statusAtual)) {
            throw new IllegalArgumentException(
                    "Apenas solicitações pendentes podem ser rejeitadas. Status atual: " + statusAtual
            );
        }

        solicitacao.setStatus("REJEITADA");

        // Devolve de forma direta os dias solicitados de volta ao saldo
        PeriodoAquisitivo periodo = solicitacao.getPeriodoAquisitivo();
        periodo.setSaldoDias(periodo.getSaldoDias() + solicitacao.getDiasSolicitados());

        periodoRepository.save(periodo);
        solicitacaoRepository.save(solicitacao);

        registrarAuditoria(
                "FERIAS",
                "REJEITAR_SOLICITACAO",
                "SolicitacaoFerias",
                solicitacao.getId(),
                descreverSolicitacao("Rejeitada solicitação", solicitacao),
                "Saldo restituído: +" + solicitacao.getDiasSolicitados() + "d | Novo saldo do período: " + periodo.getSaldoDias() + "d"
        );
    }

    public List<SolicitacaoFerias> listarTodasGerais() {
        return solicitacaoRepository.findAll();
    }

    /**
     * Regra de Negócio: Interrupção de Férias (Art. 81) — sobrecarga padrão usando a data de hoje
     */
    @Transactional
    public SolicitacaoFerias interromper(Long id) {
        return interromper(id, null, null, null);
    }

    /**
     * Regra de Negócio: Interrupção de Férias (Art. 81) com rastreabilidade completa
     */
    @Transactional
    public SolicitacaoFerias interromper(
            Long id,
            java.time.LocalDate dataInterrupcaoInformada,
            String motivoInterrupcao,
            String pbdocInterrupcao) {
        SolicitacaoFerias solicitacao = solicitacaoRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Solicitação não encontrada."));

        if (!"APROVADA".equals(solicitacao.getStatus())) {
            throw new IllegalArgumentException("Apenas férias aprovadas podem ser interrompidas.");
        }

        if (solicitacao.getModalidade() == ModalidadeFerias.INDENIZACAO) {
            throw new IllegalArgumentException("Férias convertidas em indenização pecuniária não podem ser interrompidas.");
        }

        java.time.LocalDate dataRef = dataInterrupcaoInformada != null
                ? dataInterrupcaoInformada
                : java.time.LocalDate.now();
        java.time.LocalDate dataInicio = solicitacao.getDataInicioGozo();
        int diasSolicitados = solicitacao.getDiasSolicitados();
        java.time.LocalDate dataRetornoOriginal = dataInicio.plusDays(diasSolicitados);

        // Se a data de interrupção já atingiu ou ultrapassou o término das férias, não há dias a interromper
        if (!dataRef.isBefore(dataRetornoOriginal)) {
            throw new IllegalArgumentException("Estas férias já terminaram nesta data e não podem ser interrompidas.");
        }

        int diasEfetivamenteGozados;
        int diasRestantesParaDevolver;

        // Se interrompeu ANTES de começar ou no exato primeiro dia
        if (!dataRef.isAfter(dataInicio)) {
            diasEfetivamenteGozados = 0;
            diasRestantesParaDevolver = diasSolicitados;
        } else {
            // Se interrompeu no MEIO das férias, calcula os dias efetivamente usufruídos até a véspera do retorno
            diasEfetivamenteGozados = (int) java.time.temporal.ChronoUnit.DAYS.between(dataInicio, dataRef);
            diasRestantesParaDevolver = diasSolicitados - diasEfetivamenteGozados;
        }

        // Registra status, metadados da interrupção e devolve o saldo parcial ou total
        solicitacao.setStatus("INTERROMPIDA");
        solicitacao.setDataInterrupcao(dataRef);
        solicitacao.setDiasEfetivamenteGozados(diasEfetivamenteGozados);
        solicitacao.setDiasDevolvidos(diasRestantesParaDevolver);
        solicitacao.setMotivoInterrupcao(
                motivoInterrupcao != null && !motivoInterrupcao.isBlank() ? motivoInterrupcao.trim() : null
        );
        solicitacao.setPbdocInterrupcao(
                pbdocInterrupcao != null && !pbdocInterrupcao.isBlank() ? pbdocInterrupcao.trim().toUpperCase() : null
        );

        PeriodoAquisitivo periodo = solicitacao.getPeriodoAquisitivo();
        periodo.setSaldoDias(periodo.getSaldoDias() + diasRestantesParaDevolver);

        periodoRepository.save(periodo);
        SolicitacaoFerias salva = solicitacaoRepository.save(solicitacao);

        registrarAuditoria(
                "FERIAS",
                "INTERROMPER_ART81",
                "SolicitacaoFerias",
                salva.getId(),
                descreverSolicitacao("Interrupção Art. 81", salva),
                String.format("Corte em %s | Gozados: %dd | Devolvidos: +%dd | PBDOC Ato: %s | Motivo: %s",
                        salva.getDataInterrupcao(),
                        salva.getDiasEfetivamenteGozados(),
                        salva.getDiasDevolvidos(),
                        salva.getPbdocInterrupcao() != null ? salva.getPbdocInterrupcao() : "-",
                        salva.getMotivoInterrupcao() != null ? salva.getMotivoInterrupcao() : "-")
        );

        return salva;
    }

    private void registrarAuditoria(String modulo, String acao, String entidade, Long entidadeId, String resumo, String detalhes) {
        if (auditoriaService != null) {
            auditoriaService.registrar(modulo, acao, entidade, entidadeId, resumo, detalhes);
        }
    }

    private String descreverSolicitacao(String prefixo, SolicitacaoFerias s) {
        Servidor srv = s.getPeriodoAquisitivo() != null ? s.getPeriodoAquisitivo().getServidor() : null;
        String nome = srv != null && srv.getNome() != null ? srv.getNome() : "Servidor";
        String mat = srv != null && srv.getMatricula() != null ? srv.getMatricula() : "-";
        return String.format("%s #%d (%dd) — %s (MAT %s)", prefixo, s.getId(), s.getDiasSolicitados(), nome, mat);
    }

    // Lembre-se de importar o AlertaFeriasDTO no topo do arquivo!

    /**
     * Regra de Negócio: Auditoria do Art. 79 (Painel de Risco)
     */
    public List<AlertaFeriasDTO> gerarRelatorioDeRisco() {
        // Busca todo mundo que ainda tem saldo
        List<PeriodoAquisitivo> pendentes = periodoRepository.findPeriodosComSaldoPendentes();
        java.time.LocalDate hoje = java.time.LocalDate.now();
        List<AlertaFeriasDTO> alertas = new java.util.ArrayList<>();

        for (PeriodoAquisitivo p : pendentes) {
            Servidor servidor = p.getServidor();
            if (servidor == null || !Boolean.TRUE.equals(servidor.getAtivo())) continue;

            // Alinhado ao Art. 79 (§ 2º e § 3º - LC 58/2003):
            // 1. O teto absoluto: 24 meses após o fim do período aquisitivo
            java.time.LocalDate dataLimiteAbsoluta = p.getDataFim().plusMonths(24);

            // 2. A entrada na zona de risco: 23 meses após o fim da aquisição (23º mês concessivo)
            java.time.LocalDate dataEntradaRisco = p.getDataFim().plusMonths(23);

            String nivelRisco = null;

            if (hoje.isAfter(dataLimiteAbsoluta) || hoje.isEqual(dataLimiteAbsoluta)) {
                // Já atingiu ou ultrapassou o limite legal de 24 meses
                nivelRisco = "VERMELHO";
            } else if (hoje.isAfter(dataEntradaRisco) || hoje.isEqual(dataEntradaRisco)) {
                // Entrou no 23º mês concessivo (concessão compulsória iminente)
                nivelRisco = "AMARELO";
            }

            // Se o servidor estiver em alguma das zonas de risco, adicionamos ao relatório
            if (nivelRisco != null) {
                alertas.add(new AlertaFeriasDTO(
                        servidor.getNome(),
                        servidor.getMatricula() != null ? servidor.getMatricula() : "-",
                        servidor.getLotacao() != null ? servidor.getLotacao() : "Sem Lotação",
                        p.getAnoReferencia(),
                        p.getSaldoDias(),
                        dataLimiteAbsoluta, // Mandamos a data limite real pro RH saber o prazo fatal
                        nivelRisco
                ));
            }
        }

        // Ordena para que os alertas VERMELHOS (mais graves) apareçam primeiro na lista
        alertas.sort((a, b) -> {
            if (a.nivelRisco().equals(b.nivelRisco())) {
                return a.dataLimiteGozo().compareTo(b.dataLimiteGozo()); // Se empatar a cor, ordena pela data
            }
            return a.nivelRisco().equals("VERMELHO") ? -1 : 1;
        });

        return alertas;
    }

    /**
     * Edição controlada e auditada de solicitações ainda pendentes de aprovação.
     * Revalida todas as regras estatutárias (Art. 79, Art. 80, choques de data e saldo).
     */
    @Transactional
    public SolicitacaoFerias editarPendente(Long id, SolicitacaoFeriasUpdateRequest request) {
        SolicitacaoFerias solicitacao = solicitacaoRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Solicitação não encontrada."));

        String statusAtual = solicitacao.getStatus();
        if (!"PENDENTE_CHEFIA".equals(statusAtual) && !"PENDENTE".equals(statusAtual)) {
            throw new IllegalArgumentException(
                    "Apenas solicitações pendentes de aprovação podem ser editadas. Status atual: " + statusAtual
            );
        }

        PeriodoAquisitivo periodo = solicitacao.getPeriodoAquisitivo();
        if (periodo == null) {
            throw new IllegalArgumentException("Período aquisitivo vinculado não encontrado.");
        }

        Servidor servidor = periodo.getServidor();
        if (servidor != null && !Boolean.TRUE.equals(servidor.getAtivo())) {
            throw new IllegalArgumentException("Não é possível editar solicitação de servidor desligado/inativo.");
        }

        boolean isGozo = solicitacao.getModalidade() == null || solicitacao.getModalidade() == ModalidadeFerias.GOZO;
        int novosDias = request.diasSolicitados();
        int diasAnteriores = solicitacao.getDiasSolicitados() != null ? solicitacao.getDiasSolicitados() : 0;

        if (isGozo && request.dataInicioGozo() == null) {
            throw new IllegalArgumentException("A data de início do gozo é obrigatória.");
        }

        java.time.format.DateTimeFormatter formatter = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");

        if (isGozo) {
            java.time.LocalDate novaDataInicio = request.dataInicioGozo();
            if (novaDataInicio.isBefore(java.time.LocalDate.now())) {
                throw new IllegalArgumentException("A nova data de início das férias não pode estar no passado.");
            }
            if (periodo.getDataFim() != null) {
                java.time.LocalDate dataAquisicaoDireito = periodo.getDataFim().plusDays(1);
                if (novaDataInicio.isBefore(dataAquisicaoDireito)) {
                    throw new IllegalArgumentException(
                            "Operação Bloqueada: O direito a estas férias só nasce em "
                                    + dataAquisicaoDireito.format(formatter) + "."
                    );
                }
                java.time.LocalDate dataLimiteMaxima = periodo.getDataFim().plusMonths(24);
                if (novaDataInicio.isAfter(dataLimiteMaxima)) {
                    throw new IllegalArgumentException(
                            "Operação Bloqueada: A data excede o limite legal de 24 meses (Art. 79) — até "
                                    + dataLimiteMaxima.format(formatter) + "."
                    );
                }
            }

            // Choque de datas (ignorando a própria solicitação em edição)
            if (servidor != null) {
                java.time.LocalDate novaDataFim = novaDataInicio.plusDays(novosDias - 1);
                List<SolicitacaoFerias> feriasAtivas = solicitacaoRepository
                        .findByPeriodoAquisitivoServidorIdAndStatusNotIn(
                                servidor.getId(),
                                List.of("REJEITADA", "INTERROMPIDA")
                        );
                for (SolicitacaoFerias outra : feriasAtivas) {
                    if (id.equals(outra.getId()) || outra.getModalidade() == ModalidadeFerias.INDENIZACAO
                            || outra.getDataInicioGozo() == null) {
                        continue;
                    }
                    java.time.LocalDate iniOutra = outra.getDataInicioGozo();
                    java.time.LocalDate fimOutra = iniOutra.plusDays(outra.getDiasSolicitados() - 1);
                    if (!novaDataInicio.isAfter(fimOutra) && !novaDataFim.isBefore(iniOutra)) {
                        throw new IllegalArgumentException(
                                String.format("Choque de datas: O servidor já possui outra parcela de %s a %s.",
                                        iniOutra.format(formatter), fimOutra.format(formatter))
                        );
                    }
                }
            }
        }

        // Art. 80 (Raios X)
        if (servidor != null && Boolean.TRUE.equals(servidor.getOperadorRaioX())) {
            if (novosDias != 20) {
                throw new IllegalArgumentException(
                        "Pelo Art. 80 do Estatuto, operadores de Raios X devem solicitar obrigatoriamente 20 dias."
                );
            }
            if (Boolean.TRUE.equals(request.abonoPecuniario())) {
                throw new IllegalArgumentException(
                        "Operadores de Raios X (Art. 80) não podem optar por abono pecuniário de 1/3."
                );
            }
        }

        int saldoDisponivel = (periodo.getSaldoDias() != null ? periodo.getSaldoDias() : 0) + diasAnteriores;
        if (novosDias > saldoDisponivel) {
            throw new IllegalArgumentException(
                    "Saldo insuficiente no período para esta alteração. Máximo disponível: " + saldoDisponivel + " dia(s)."
            );
        }

        String antes = String.format("Início: %s | Dias: %dd | PBDOC: %s | Chefia: %s | Abono: %s",
                solicitacao.getDataInicioGozo() != null ? solicitacao.getDataInicioGozo() : "N/A",
                diasAnteriores,
                solicitacao.getNumeroPbdoc() != null ? solicitacao.getNumeroPbdoc() : "-",
                solicitacao.getChefeImediato() != null ? solicitacao.getChefeImediato() : "-",
                Boolean.TRUE.equals(solicitacao.getAbonoPecuniario()) ? "Sim" : "Não");

        periodo.setSaldoDias(saldoDisponivel - novosDias);
        solicitacao.setDataInicioGozo(isGozo ? request.dataInicioGozo() : null);
        solicitacao.setDiasSolicitados(novosDias);
        solicitacao.setAbonoPecuniario(isGozo && Boolean.TRUE.equals(request.abonoPecuniario()));
        solicitacao.setNumeroPbdoc(request.numeroPbdoc().trim().toUpperCase());
        solicitacao.setChefeImediato(normalizarChefeImediato(request.chefeImediato()));

        periodoRepository.save(periodo);
        SolicitacaoFerias salva = solicitacaoRepository.save(solicitacao);

        String depois = String.format("Início: %s | Dias: %dd | PBDOC: %s | Chefia: %s | Abono: %s",
                salva.getDataInicioGozo() != null ? salva.getDataInicioGozo() : "N/A",
                salva.getDiasSolicitados(),
                salva.getNumeroPbdoc(),
                salva.getChefeImediato() != null ? salva.getChefeImediato() : "-",
                Boolean.TRUE.equals(salva.getAbonoPecuniario()) ? "Sim" : "Não");

        registrarAuditoria(
                "FERIAS",
                "EDITAR_SOLICITACAO",
                "SolicitacaoFerias",
                salva.getId(),
                String.format("Solicitação pendente editada: %s (MAT %s)",
                        servidor != null ? servidor.getNome() : "Servidor",
                        servidor != null ? servidor.getMatricula() : "-"),
                "Antes [" + antes + "] → Depois [" + depois + "]"
        );

        return salva;
    }

    private String normalizarChefeImediato(String chefeImediato) {
        if (chefeImediato == null) {
            return null;
        }
        String limpo = chefeImediato.trim().replaceAll("\\s+", " ").toUpperCase();
        return limpo.isEmpty() ? null : limpo;
    }

}