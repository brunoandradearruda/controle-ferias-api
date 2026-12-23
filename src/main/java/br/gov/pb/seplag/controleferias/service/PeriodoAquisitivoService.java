package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.OcorrenciaPeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.TipoOcorrenciaPeriodo;
import br.gov.pb.seplag.controleferias.dto.PeriodoAquisitivoResponse;
import br.gov.pb.seplag.controleferias.repository.OcorrenciaPeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PeriodoAquisitivoService {

    private final PeriodoAquisitivoRepository periodoRepository;
    private final OcorrenciaPeriodoAquisitivoRepository ocorrenciaRepository;
    private final AuditoriaService auditoriaService;

    /**
     * Gera um período aquisitivo padrão baseado na data de admissão do servidor
     */
    @Transactional
    public PeriodoAquisitivo gerarPeriodoPorAnoReferencia(Servidor servidor, int anoReferencia) {
        PeriodoAquisitivo periodo = new PeriodoAquisitivo();
        periodo.setServidor(servidor);
        periodo.setAnoReferencia(anoReferencia);

        LocalDate dataAdmissao = servidor.getDataAdmissao();
        int anoInicio = anoReferencia - 1;
        int mesInicio = dataAdmissao.getMonthValue();
        int diaInicio = Math.min(dataAdmissao.getDayOfMonth(), YearMonth.of(anoInicio, mesInicio).lengthOfMonth());
        LocalDate dataInicio = LocalDate.of(anoInicio, mesInicio, diaInicio);
        LocalDate dataFim = dataInicio.plusYears(1).minusDays(1);

        periodo.setDataInicio(dataInicio);
        periodo.setDataFim(dataFim);
        // Art. 80: operadores de Raios X têm direito a 20 dias por semestre (40 dias/ano)
        periodo.setSaldoDias(Boolean.TRUE.equals(servidor.getOperadorRaioX()) ? 40 : 30);

        return periodoRepository.save(periodo);
    }

    /**
     * Regra de Negócio: Suspender temporariamente a contagem de um ciclo de férias
     */
    @Transactional
    public void suspenderCiclo(Long periodoId, LocalDate dataSuspensao, String numeroPbdoc, String justificativa) {
        PeriodoAquisitivo periodo = periodoRepository.findById(periodoId)
                .orElseThrow(() -> new IllegalArgumentException("Período aquisitivo não encontrado."));

        if (dataSuspensao == null) {
            throw new IllegalArgumentException("A data de suspensão é obrigatória.");
        }
        if (numeroPbdoc == null || numeroPbdoc.isBlank()) {
            throw new IllegalArgumentException("O número do processo PBDOC é obrigatório.");
        }

        List<OcorrenciaPeriodoAquisitivo> ocorrencias = periodo.getOcorrencias();
        if (ocorrencias != null && !ocorrencias.isEmpty()) {
            OcorrenciaPeriodoAquisitivo ultima = ocorrencias.get(ocorrencias.size() - 1);
            if (ultima.getTipo() == TipoOcorrenciaPeriodo.SUSPENSAO) {
                throw new IllegalStateException("Este período aquisitivo já possui uma suspensão em aberto. Registre a retomada antes de suspender novamente.");
            }
        }

        if (dataSuspensao.isBefore(periodo.getDataInicio()) || dataSuspensao.isAfter(periodo.getDataFim())) {
            throw new IllegalArgumentException("A data de suspensão deve estar dentro do intervalo do período atual.");
        }

        OcorrenciaPeriodoAquisitivo ocorrencia = new OcorrenciaPeriodoAquisitivo();
        ocorrencia.setPeriodoAquisitivo(periodo);
        ocorrencia.setTipo(TipoOcorrenciaPeriodo.SUSPENSAO);
        ocorrencia.setDataEvento(dataSuspensao);
        ocorrencia.setNumeroPbdoc(numeroPbdoc.trim().toUpperCase());
        ocorrencia.setJustificativa(justificativa != null ? justificativa.trim() : null);

        ocorrenciaRepository.save(ocorrencia);

        if (auditoriaService != null) {
            String srvDesc = periodo.getServidor() != null
                    ? periodo.getServidor().getNome() + " (MAT " + periodo.getServidor().getMatricula() + ")"
                    : "Servidor";
            auditoriaService.registrar(
                    "PERIODO",
                    "SUSPENDER_CICLO",
                    "PeriodoAquisitivo",
                    periodo.getId(),
                    String.format("Ciclo %d/%d suspenso — %s", periodo.getAnoReferencia() - 1, periodo.getAnoReferencia(), srvDesc),
                    String.format("Data: %s | PBDOC: %s | Justificativa: %s",
                            ocorrencia.getDataEvento(), ocorrencia.getNumeroPbdoc(),
                            ocorrencia.getJustificativa() != null ? ocorrencia.getJustificativa() : "-")
            );
        }
    }

    /**
     * Regra de Negócio: Retomar o ciclo e recalcular matematicamente a nova Data Fim
     */
    @Transactional
    public void retomarCiclo(Long periodoId, LocalDate dataRetomada, String numeroPbdoc, String justificativa) {
        PeriodoAquisitivo periodo = periodoRepository.findById(periodoId)
                .orElseThrow(() -> new IllegalArgumentException("Período aquisitivo não encontrado."));

        if (dataRetomada == null) {
            throw new IllegalArgumentException("A data de retomada é obrigatória.");
        }
        if (numeroPbdoc == null || numeroPbdoc.isBlank()) {
            throw new IllegalArgumentException("O número do processo PBDOC é obrigatório.");
        }

        List<OcorrenciaPeriodoAquisitivo> ocorrencias = periodo.getOcorrencias();
        if (ocorrencias == null || ocorrencias.isEmpty()
                || ocorrencias.get(ocorrencias.size() - 1).getTipo() != TipoOcorrenciaPeriodo.SUSPENSAO) {
            throw new IllegalStateException("Não é possível retomar um ciclo que não está suspenso.");
        }

        // Última ocorrência é garantidamente a suspensão em aberto
        OcorrenciaPeriodoAquisitivo ultimaSuspensao = ocorrencias.get(ocorrencias.size() - 1);

        if (dataRetomada.isBefore(ultimaSuspensao.getDataEvento())) {
            throw new IllegalArgumentException("A data de retomada não pode ser anterior à data de suspensão.");
        }

        // --- CÁLCULO DOS DIAS CONGELADOS ---
        long diasRestantes = ChronoUnit.DAYS.between(ultimaSuspensao.getDataEvento(), periodo.getDataFim());

        // A nova data fim empurra os dias restantes a partir da data de retorno ao trabalho
        LocalDate novaDataFim = dataRetomada.plusDays(diasRestantes);
        periodo.setDataFim(novaDataFim);

        // Registra o evento de retomada
        OcorrenciaPeriodoAquisitivo ocorrencia = new OcorrenciaPeriodoAquisitivo();
        ocorrencia.setPeriodoAquisitivo(periodo);
        ocorrencia.setTipo(TipoOcorrenciaPeriodo.RETOMADA);
        ocorrencia.setDataEvento(dataRetomada);
        ocorrencia.setNumeroPbdoc(numeroPbdoc.trim().toUpperCase());
        ocorrencia.setJustificativa(justificativa != null ? justificativa.trim() : null);

        ocorrenciaRepository.save(ocorrencia);
        periodoRepository.save(periodo);

        if (auditoriaService != null) {
            String srvDesc = periodo.getServidor() != null
                    ? periodo.getServidor().getNome() + " (MAT " + periodo.getServidor().getMatricula() + ")"
                    : "Servidor";
            auditoriaService.registrar(
                    "PERIODO",
                    "RETOMAR_CICLO",
                    "PeriodoAquisitivo",
                    periodo.getId(),
                    String.format("Ciclo %d/%d retomado — %s", periodo.getAnoReferencia() - 1, periodo.getAnoReferencia(), srvDesc),
                    String.format("Retomada: %s | Nova Data Fim: %s | PBDOC: %s",
                            ocorrencia.getDataEvento(), novaDataFim, ocorrencia.getNumeroPbdoc())
            );
        }
    }

    /**
     * Retorna todos os períodos aquisitivos cadastrados no banco
     */
    public List<PeriodoAquisitivo> listarTodos() {
        return periodoRepository.findAll();
    }

    /**
     * Retorna os períodos aquisitivos de um servidor já convertidos em DTO seguro contra recursão JSON
     */
    @Transactional(readOnly = true)
    public List<PeriodoAquisitivoResponse> listarPorServidor(Long servidorId) {
        return periodoRepository.findByServidorId(servidorId).stream()
                .map(PeriodoAquisitivoResponse::new)
                .toList();
    }
}