package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.ModalidadeFerias;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.dto.CoberturaSetorResponse;
import br.gov.pb.seplag.controleferias.dto.CoberturaSetorResponse.ColegaSobrepostoDTO;
import br.gov.pb.seplag.controleferias.dto.CoberturaSetorResponse.SugestaoJanelaDTO;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * Motor de análise de cobertura e sobreposição de férias por setor.
 * Fundamentado na Portaria SEPLAG nº 052/2022 (Art. 4º, §1º) e na LC nº 58/2003.
 */
@Service
@RequiredArgsConstructor
public class CoberturaSetorService {

    private static final Set<String> STATUS_ATIVOS_COBERTURA = Set.of(
            "APROVADA", "PENDENTE", "PENDENTE_CHEFIA", "INTERROMPIDA"
    );
    private static final int LIMITE_CRITICO_AUSENCIA_PERCENTUAL = 30;
    private static final int HORIZONTE_SUGESTAO_DIAS = 180;

    private final ServidorRepository servidorRepository;
    private final SolicitacaoFeriasRepository solicitacaoRepository;
    private final EscopoAcessoService escopoAcessoService;

    private record FaixaFerias(
            Long servidorId,
            String nome,
            String matricula,
            String cargo,
            LocalDate inicio,
            LocalDate fim,
            String statusRotulo
    ) {}

    public CoberturaSetorResponse simularCobertura(
            Long servidorId,
            LocalDate dataInicio,
            int dias,
            Long excluirSolicitacaoId,
            LocalDate limiteLegal
    ) {
        if (servidorId == null) {
            throw new IllegalArgumentException("Informe o servidor para análise de cobertura.");
        }
        if (dataInicio == null) {
            throw new IllegalArgumentException("Informe a data de início das férias.");
        }
        if (dias < 1 || dias > 40) {
            throw new IllegalArgumentException("A quantidade de dias deve estar entre 1 e 40.");
        }

        Servidor servidorAlvo = servidorRepository.findById(servidorId)
                .orElseThrow(() -> new NoSuchElementException("Servidor não encontrado."));
        escopoAcessoService.validarAcessoServidor(servidorAlvo);

        boolean anonimizar = escopoAcessoService.obterContextoAtual()
                .map(EscopoAcessoService.ContextoUsuario::isServidor)
                .orElse(false);

        LocalDate dataFim = dataInicio.plusDays(dias - 1L);
        String setor = servidorAlvo.getLotacao() != null && !servidorAlvo.getLotacao().isBlank()
                ? servidorAlvo.getLotacao().trim()
                : "Sem Lotação";

        List<Servidor> servidoresAtivosSetor = servidorRepository.findAll().stream()
                .filter(s -> !Boolean.FALSE.equals(s.getAtivo()))
                .filter(s -> s.getLotacao() != null && s.getLotacao().trim().equalsIgnoreCase(setor))
                .toList();

        int ativosNoSetor = Math.max(1, servidoresAtivosSetor.size());

        List<FaixaFerias> faixasColegas = new ArrayList<>();
        boolean conflitoProprio = false;

        for (SolicitacaoFerias sol : solicitacaoRepository.findAll()) {
            if (sol == null || (sol.getId() != null && sol.getId().equals(excluirSolicitacaoId))) {
                continue;
            }
            if (sol.getModalidade() == ModalidadeFerias.INDENIZACAO) {
                continue;
            }
            if (sol.getDataInicioGozo() == null || sol.getDiasSolicitados() == null || sol.getDiasSolicitados() <= 0) {
                continue;
            }
            String st = sol.getStatus() != null ? sol.getStatus().trim().toUpperCase() : "";
            if (!STATUS_ATIVOS_COBERTURA.contains(st)) {
                continue;
            }
            if (sol.getPeriodoAquisitivo() == null || sol.getPeriodoAquisitivo().getServidor() == null) {
                continue;
            }

            Servidor dono = sol.getPeriodoAquisitivo().getServidor();
            if (Boolean.FALSE.equals(dono.getAtivo())) {
                continue;
            }

            LocalDate iniSol = sol.getDataInicioGozo();
            LocalDate fimSol = ("INTERROMPIDA".equals(st) && sol.getDataInterrupcao() != null)
                    ? sol.getDataInterrupcao().minusDays(1)
                    : iniSol.plusDays(sol.getDiasSolicitados() - 1L);
            if (fimSol.isBefore(iniSol)) {
                continue;
            }

            if (dono.getId() != null && dono.getId().equals(servidorAlvo.getId())) {
                if (!iniSol.isAfter(dataFim) && !fimSol.isBefore(dataInicio)) {
                    conflitoProprio = true;
                }
                continue;
            }

            if (dono.getLotacao() == null || !dono.getLotacao().trim().equalsIgnoreCase(setor)) {
                continue;
            }

            String rotuloStatus = switch (st) {
                case "APROVADA" -> "Aprovada";
                case "INTERROMPIDA" -> "Interrompida";
                default -> "Pendente";
            };

            faixasColegas.add(new FaixaFerias(
                    dono.getId(),
                    dono.getNome(),
                    dono.getMatricula(),
                    dono.getCargo(),
                    iniSol,
                    fimSol,
                    rotuloStatus
            ));
        }

        // Cálculo dia a dia para encontrar o pico exato de ausências simultâneas (sem dupla contagem)
        int picoColegasNoIntervalo = 0;
        LocalDate diaPico = dataInicio;

        for (LocalDate dia = dataInicio; !dia.isAfter(dataFim); dia = dia.plusDays(1)) {
            Set<Long> colegasAusentesNoDia = new HashSet<>();
            for (FaixaFerias faixa : faixasColegas) {
                if (!dia.isBefore(faixa.inicio()) && !dia.isAfter(faixa.fim())) {
                    colegasAusentesNoDia.add(faixa.servidorId());
                }
            }
            if (colegasAusentesNoDia.size() > picoColegasNoIntervalo) {
                picoColegasNoIntervalo = colegasAusentesNoDia.size();
                diaPico = dia;
            }
        }

        // Lista detalhada de colegas sobrepostos (anonimizando se for ROLE_SERVIDOR — LGPD)
        List<FaixaFerias> sobrepostasOrdenadas = faixasColegas.stream()
                .filter(f -> !f.inicio().isAfter(dataFim) && !f.fim().isBefore(dataInicio))
                .sorted(Comparator.comparing(FaixaFerias::inicio).thenComparing(FaixaFerias::nome))
                .toList();

        Map<Long, Integer> indiceAnonimoPorServidor = new HashMap<>();
        List<ColegaSobrepostoDTO> colegasSobrepostos = new ArrayList<>();
        for (FaixaFerias f : sobrepostasOrdenadas) {
            LocalDate iniSob = f.inicio().isAfter(dataInicio) ? f.inicio() : dataInicio;
            LocalDate fimSob = f.fim().isBefore(dataFim) ? f.fim() : dataFim;
            int diasSob = (int) ChronoUnit.DAYS.between(iniSob, fimSob) + 1;

            int numAnon = indiceAnonimoPorServidor.computeIfAbsent(
                    f.servidorId(),
                    k -> indiceAnonimoPorServidor.size() + 1
            );

            colegasSobrepostos.add(new ColegaSobrepostoDTO(
                    anonimizar ? "Colega do setor #" + numAnon : f.nome(),
                    anonimizar ? null : f.matricula(),
                    anonimizar ? null : f.cargo(),
                    f.inicio(),
                    f.fim(),
                    f.statusRotulo(),
                    diasSob,
                    iniSob,
                    fimSob
            ));
        }

        int picoAusentesComEste = Math.min(ativosNoSetor, picoColegasNoIntervalo + 1);
        int minimoPresentes = Math.max(0, ativosNoSetor - picoAusentesComEste);
        int percentualPicoAusentes = (int) Math.round((picoAusentesComEste * 100.0) / ativosNoSetor);
        int percentualCoberturaMinima = Math.max(0, 100 - percentualPicoAusentes);

        boolean temSobreposicao = !colegasSobrepostos.isEmpty();
        boolean setorSemCobertura = temSobreposicao && ativosNoSetor > 1 && minimoPresentes == 0;

        String nivelRisco;
        if (!temSobreposicao) {
            nivelRisco = "SEM_CONFLITO";
        } else if (setorSemCobertura || percentualPicoAusentes >= LIMITE_CRITICO_AUSENCIA_PERCENTUAL) {
            nivelRisco = "CRITICO";
        } else {
            nivelRisco = "ATENCAO";
        }

        SugestaoJanelaDTO sugestao = temSobreposicao
                ? buscarProximaJanelaLivre(dataInicio, dias, faixasColegas, picoColegasNoIntervalo, limiteLegal)
                : null;

        return new CoberturaSetorResponse(
                setor,
                dataInicio,
                dataFim,
                ativosNoSetor,
                picoAusentesComEste,
                minimoPresentes,
                percentualPicoAusentes,
                percentualCoberturaMinima,
                temSobreposicao ? diaPico : null,
                nivelRisco,
                setorSemCobertura,
                anonimizar,
                conflitoProprio,
                colegasSobrepostos,
                sugestao
        );
    }

    private SugestaoJanelaDTO buscarProximaJanelaLivre(
            LocalDate dataBase,
            int dias,
            List<FaixaFerias> faixasColegas,
            int picoColegasAtual,
            LocalDate limiteLegal
    ) {
        LocalDate tetoBusca = dataBase.plusDays(HORIZONTE_SUGESTAO_DIAS);
        if (limiteLegal != null && limiteLegal.isBefore(tetoBusca)) {
            tetoBusca = limiteLegal;
        }

        LocalDate melhorInicioMenorImpacto = null;
        int menorPicoEncontrado = picoColegasAtual;

        for (LocalDate candidato = dataBase.plusDays(1); !candidato.isAfter(tetoBusca); candidato = candidato.plusDays(1)) {
            DayOfWeek dow = candidato.getDayOfWeek();
            if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
                continue;
            }

            LocalDate fimCandidato = candidato.plusDays(dias - 1L);
            int picoCandidato = calcularPicoColegas(candidato, fimCandidato, faixasColegas);

            if (picoCandidato == 0) {
                return new SugestaoJanelaDTO(
                        candidato,
                        fimCandidato,
                        true,
                        1,
                        "Próxima janela sem sobreposição no setor"
                );
            }

            if (picoCandidato < menorPicoEncontrado) {
                menorPicoEncontrado = picoCandidato;
                melhorInicioMenorImpacto = candidato;
            }
        }

        if (melhorInicioMenorImpacto != null) {
            return new SugestaoJanelaDTO(
                    melhorInicioMenorImpacto,
                    melhorInicioMenorImpacto.plusDays(dias - 1L),
                    false,
                    menorPicoEncontrado + 1,
                    "Janela alternativa com menor impacto no setor"
            );
        }

        return null;
    }

    private int calcularPicoColegas(LocalDate inicio, LocalDate fim, List<FaixaFerias> faixasColegas) {
        int pico = 0;
        for (LocalDate d = inicio; !d.isAfter(fim); d = d.plusDays(1)) {
            Set<Long> ids = new HashSet<>();
            for (FaixaFerias f : faixasColegas) {
                if (!d.isBefore(f.inicio()) && !d.isAfter(f.fim())) {
                    ids.add(f.servidorId());
                }
            }
            if (ids.size() > pico) {
                pico = ids.size();
            }
        }
        return pico;
    }
}
