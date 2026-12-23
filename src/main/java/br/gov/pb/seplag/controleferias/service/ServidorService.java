package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.Afastamento;
import br.gov.pb.seplag.controleferias.domain.TipoAfastamento;
import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.repository.AfastamentoRepository;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ServidorService {

    private final ServidorRepository servidorRepository;
    private final PeriodoAquisitivoService periodoService;
    private final PeriodoAquisitivoRepository periodoAquisitivoRepository;
    private final SolicitacaoFeriasRepository solicitacaoFeriasRepository;

    // ---> NOVO: Repositório de Afastamentos Injetado <---
    private final AfastamentoRepository afastamentoRepository;
    private final AuditoriaService auditoriaService;

    @Transactional
    public Servidor cadastrar(Servidor servidor) {
        // 1. Salva o servidor primeiro
        Servidor servidorSalvo = servidorRepository.save(servidor);

        int anoAtual = LocalDate.now().getYear(); // 2026
        int anoAdmissao = servidor.getDataAdmissao().getYear();

        // 2. REGRA DE OURO: Só automatiza o primeiro período se o servidor for NOVATO do ano atual
        if (anoAdmissao == anoAtual) {
            // Ex: Alan admitido em 2026 -> Gera automaticamente o período de 2026/2027
            int anoReferenciaPeriodoInicial = anoAtual + 1;
            periodoService.gerarPeriodoPorAnoReferencia(servidorSalvo, anoReferenciaPeriodoInicial);
        }
        // Se for VETERANO (anoAdmissao < anoAtual), o bloco acima é ignorado.
        // O servidor é salvo sem nenhum período automático, aguardando a inserção manual do RH.

        registrarAuditoria(
                "SERVIDOR",
                "CADASTRAR_SERVIDOR",
                "Servidor",
                servidorSalvo.getId(),
                String.format("Servidor cadastrado: %s (MAT %s)", servidorSalvo.getNome(), servidorSalvo.getMatricula()),
                String.format("Lotação: %s | Cargo: %s | Admissão: %s | Raios X: %s",
                        servidorSalvo.getLotacao(), servidorSalvo.getCargo(), servidorSalvo.getDataAdmissao(),
                        Boolean.TRUE.equals(servidorSalvo.getOperadorRaioX()) ? "Sim" : "Não")
        );

        return servidorSalvo;
    }

    public List<Servidor> listarTodos() {
        return servidorRepository.findAll();
    }

    @Transactional
    public void inativarServidor(Long id, String motivo) {
        Servidor servidor = servidorRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Servidor não encontrado."));

        servidor.setAtivo(false);
        servidor.setMotivoDesligamento(motivo);
        servidorRepository.save(servidor);

        registrarAuditoria(
                "SERVIDOR",
                "INATIVAR_SERVIDOR",
                "Servidor",
                servidor.getId(),
                String.format("Servidor desligado/inativado: %s (MAT %s)", servidor.getNome(), servidor.getMatricula()),
                "Motivo: " + (motivo != null ? motivo : "-")
        );
    }

    @Transactional
    public void reativarServidor(Long id) {
        Servidor servidor = servidorRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Servidor não encontrado."));

        servidor.setAtivo(true);
        servidorRepository.save(servidor);

        registrarAuditoria(
                "SERVIDOR",
                "REATIVAR_SERVIDOR",
                "Servidor",
                servidor.getId(),
                String.format("Servidor reativado: %s (MAT %s)", servidor.getNome(), servidor.getMatricula()),
                "Lotação: " + servidor.getLotacao()
        );
    }

    @Transactional
    public void adicionarPeriodoAcumulado(Long servidorId, int anoReferencia) {
        Servidor servidor = servidorRepository.findById(servidorId)
                .orElseThrow(() -> new IllegalArgumentException("Servidor não encontrado."));

        // Proteção contra duplicidade: verifica se o RH já cadastrou esse ano atrasado
        boolean jaExiste = servidor.getPeriodosAquisitivos().stream()
                .anyMatch(p -> p.getAnoReferencia() == anoReferencia);

        if (jaExiste) {
            throw new IllegalArgumentException("O período de " + anoReferencia + " já está cadastrado para este servidor.");
        }

        // Se não existir, gera o pote com a nossa mágica baseada na admissão
        periodoService.gerarPeriodoPorAnoReferencia(servidor, anoReferencia);

        registrarAuditoria(
                "PERIODO",
                "ADICIONAR_PASSIVO",
                "PeriodoAquisitivo",
                servidor.getId(),
                String.format("Período acumulado %d/%d adicionado para %s (MAT %s)",
                        anoReferencia - 1, anoReferencia, servidor.getNome(), servidor.getMatricula()),
                null
        );
    }

    @Transactional
    public void gerarHistoricoGozadoSimulado(Long servidorId, int anoInicio, int anoFim) {
        Servidor servidor = servidorRepository.findById(servidorId)
                .orElseThrow(() -> new RuntimeException("Servidor não encontrado"));

        for (int ano = anoInicio; ano <= anoFim; ano++) {

            // 1. Cria o Período Aquisitivo (Ex: 2010/2011)
            PeriodoAquisitivo periodo = new PeriodoAquisitivo();
            periodo.setServidor(servidor);
            periodo.setAnoReferencia(ano + 1);
            periodo.setDataInicio(LocalDate.of(ano, servidor.getDataAdmissao().getMonth(), servidor.getDataAdmissao().getDayOfMonth()));
            periodo.setDataFim(periodo.getDataInicio().plusYears(1).minusDays(1));
            periodo.setSaldoDias(0);

            // Salvando no repositório correto
            PeriodoAquisitivo periodoSalvo = periodoAquisitivoRepository.save(periodo);

            // 2. Cria a Solicitação de Férias já GOZADA daquele período
            SolicitacaoFerias solicitacao = new SolicitacaoFerias();
            solicitacao.setPeriodoAquisitivo(periodoSalvo);
            solicitacao.setDiasSolicitados(30);

            // Simula que ele tirou as férias 1 mês depois que o período fechou
            LocalDate inicioGozo = periodoSalvo.getDataFim().plusMonths(1);
            solicitacao.setDataInicioGozo(inicioGozo);

            solicitacao.setStatus("APROVADA"); // Status final de quem já viajou
            solicitacao.setNumeroPbdoc("MOCK-" + ano + "/0000");

            // Salvando no repositório correto
            solicitacaoFeriasRepository.save(solicitacao);
        }
    }

    // ==============================================================================
    // ---> REGRA: RECALCULAR FÉRIAS APÓS AFASTAMENTO (Com PBDOC e Justificativa) <---
    // ==============================================================================
    @Transactional
    public Afastamento registrarAfastamento(
            Long servidorId,
            TipoAfastamento tipo,
            LocalDate dataInicio,
            LocalDate dataFim,
            String numeroPbdoc,
            String justificativa) {

        if (tipo == null) {
            throw new IllegalArgumentException("O tipo legal do afastamento é obrigatório.");
        }
        if (dataInicio == null || dataFim == null) {
            throw new IllegalArgumentException("As datas de início e fim do afastamento são obrigatórias.");
        }
        if (dataInicio.isAfter(dataFim)) {
            throw new IllegalArgumentException("A data de início não pode ser posterior à data fim do afastamento.");
        }
        if (numeroPbdoc == null || numeroPbdoc.trim().length() < 3) {
            throw new IllegalArgumentException("Informe um número de processo PBDOC válido para o afastamento.");
        }

        Servidor servidor = servidorRepository.findById(servidorId)
                .orElseThrow(() -> new IllegalArgumentException("Servidor não encontrado."));

        // 1. Cria e salva o afastamento
        Afastamento afastamento = new Afastamento();
        afastamento.setServidor(servidor);
        afastamento.setTipo(tipo);
        afastamento.setDataInicio(dataInicio);
        afastamento.setDataFim(dataFim);
        afastamento.setNumeroPbdoc(numeroPbdoc.trim().toUpperCase());
        afastamento.setJustificativa(
                justificativa != null && !justificativa.isBlank() ? justificativa.trim() : null
        );
        afastamento.calcularDias();

        Afastamento salvo = afastamentoRepository.save(afastamento);

        // 2. Busca todos os períodos aquisitivos do servidor
        List<PeriodoAquisitivo> periodos = periodoAquisitivoRepository.findByServidorId(servidorId);

        // 3. Encontra qual período estava "correndo" durante o afastamento e ajusta a data final
        for (PeriodoAquisitivo periodo : periodos) {
            // Verifica se o afastamento COMEÇOU dentro da vigência deste período aquisitivo
            if (periodo.getDataInicio() != null
                    && !dataInicio.isBefore(periodo.getDataInicio())
                    && (periodo.getDataFim() == null || !dataInicio.isAfter(periodo.getDataFim()))) {

                // Empurra a dataFim do período para frente, somando os exatos dias do afastamento
                if (periodo.getDataFim() != null) {
                    periodo.setDataFim(periodo.getDataFim().plusDays(afastamento.getQuantidadeDias()));
                    periodoAquisitivoRepository.save(periodo);
                }
                break; // Atingiu o objetivo, encerra o loop
            }
        }

        registrarAuditoria(
                "PERIODO",
                "REGISTRAR_AFASTAMENTO",
                "Afastamento",
                salvo.getId(),
                String.format("Afastamento (%s) de %dd para %s (MAT %s)",
                        salvo.getTipo(), salvo.getQuantidadeDias(), servidor.getNome(), servidor.getMatricula()),
                String.format("Período: %s a %s | PBDOC: %s | Justificativa: %s",
                        salvo.getDataInicio(), salvo.getDataFim(), salvo.getNumeroPbdoc(),
                        salvo.getJustificativa() != null ? salvo.getJustificativa() : "-")
        );

        return salvo;
    }

    @Transactional
    public int remanejarEmLote(List<Long> servidorIds, String novaLotacao) {
        if (servidorIds == null || servidorIds.isEmpty()) {
            throw new IllegalArgumentException("Selecione ao menos um servidor para remanejamento.");
        }
        if (novaLotacao == null || novaLotacao.isBlank()) {
            throw new IllegalArgumentException("Informe o setor de destino para o remanejamento.");
        }

        String destinoNormalizado = novaLotacao.trim();
        List<Servidor> servidores = servidorRepository.findAllById(servidorIds);
        if (servidores.isEmpty()) {
            throw new IllegalArgumentException("Nenhum servidor válido encontrado para remanejamento.");
        }

        for (Servidor servidor : servidores) {
            servidor.setLotacao(destinoNormalizado);
        }
        servidorRepository.saveAll(servidores);

        registrarAuditoria(
                "SERVIDOR",
                "REMANEJAR_LOTE",
                "Servidor",
                servidores.size() == 1 ? servidores.get(0).getId() : null,
                String.format("Remanejamento de %d servidor(es) para %s", servidores.size(), destinoNormalizado),
                "Matrículas: " + servidores.stream().map(Servidor::getMatricula).toList()
        );
        return servidores.size();
    }

    private void registrarAuditoria(String modulo, String acao, String entidade, Long entidadeId, String resumo, String detalhes) {
        if (auditoriaService != null) {
            auditoriaService.registrar(modulo, acao, entidade, entidadeId, resumo, detalhes);
        }
    }
}