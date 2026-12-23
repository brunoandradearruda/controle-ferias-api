package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.dto.PeriodoAquisitivoDTO;
import br.gov.pb.seplag.controleferias.domain.Afastamento;
import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.repository.AfastamentoRepository;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
public class CalculadoraPeriodoService {

    private final AfastamentoRepository afastamentoRepository;
    private final SolicitacaoFeriasRepository solicitacaoFeriasRepository;
    private final PeriodoAquisitivoRepository periodoAquisitivoRepository;

    public CalculadoraPeriodoService(
            AfastamentoRepository afastamentoRepository,
            SolicitacaoFeriasRepository solicitacaoFeriasRepository,
            PeriodoAquisitivoRepository periodoAquisitivoRepository) {
        this.afastamentoRepository = afastamentoRepository;
        this.solicitacaoFeriasRepository = solicitacaoFeriasRepository;
        this.periodoAquisitivoRepository = periodoAquisitivoRepository;
    }

    @Transactional
    public List<PeriodoAquisitivoDTO> calcularPeriodosDisponiveis(Servidor servidor) {
        List<PeriodoAquisitivoDTO> periodos = new ArrayList<>();

        if (servidor.getDataAdmissao() == null || !Boolean.TRUE.equals(servidor.getAtivo())) {
            return periodos;
        }

        // Busca os períodos que já existem no banco de dados para este servidor
        List<PeriodoAquisitivo> periodosNoBanco = periodoAquisitivoRepository.findByServidorId(servidor.getId());

        LocalDate inicioPeriodoAtual = servidor.getDataAdmissao();
        LocalDate hoje = LocalDate.now();

        while (!inicioPeriodoAtual.isAfter(hoje)) {

            final LocalDate dataInicioLoop = inicioPeriodoAtual;
            LocalDate previsaoFimPeriodo = inicioPeriodoAtual.plusYears(1).minusDays(1);

            List<Afastamento> afastamentos = afastamentoRepository.findAfastamentosQuePausamContagem(
                    servidor.getId(), dataInicioLoop, previsaoFimPeriodo
            );

            long diasPausados = 0;
            for (Afastamento af : afastamentos) {
                LocalDate inicioSobreposicao = af.getDataInicio().isBefore(dataInicioLoop)
                        ? dataInicioLoop
                        : af.getDataInicio();
                LocalDate fimSobreposicao = af.getDataFim().isAfter(previsaoFimPeriodo)
                        ? previsaoFimPeriodo
                        : af.getDataFim();
                if (!fimSobreposicao.isBefore(inicioSobreposicao)) {
                    diasPausados += ChronoUnit.DAYS.between(inicioSobreposicao, fimSobreposicao) + 1;
                }
            }

            LocalDate fimPeriodoCalculado = previsaoFimPeriodo.plusDays(diasPausados);

            // Sincroniza com o período persistido no banco (preservando saldo real e ajustes por ocorrência/interrupção)
            PeriodoAquisitivo periodoReal = periodosNoBanco.stream()
                    .filter(p -> p.getDataInicio() != null && p.getDataInicio().equals(dataInicioLoop))
                    .findFirst()
                    .orElse(null);

            LocalDate fimPeriodoReal = (periodoReal != null && periodoReal.getDataFim() != null)
                    ? periodoReal.getDataFim()
                    : fimPeriodoCalculado;

            int diasDireitoAnual = Boolean.TRUE.equals(servidor.getOperadorRaioX()) ? 40 : 30;
            int saldo;
            if (periodoReal != null && periodoReal.getSaldoDias() != null) {
                // Fonte autoritativa: saldoDias persistido (já reflete gozos, rejeições e devoluções parciais do Art. 81)
                saldo = periodoReal.getSaldoDias();
            } else {
                Integer diasGozados = solicitacaoFeriasRepository.sumDiasGozadosPorPeriodo(
                        servidor.getId(), dataInicioLoop, fimPeriodoReal
                );
                if (diasGozados == null) diasGozados = 0;
                saldo = Math.max(0, diasDireitoAnual - diasGozados);
            }

            if (saldo > 0) {
                String refCalculada = dataInicioLoop.getYear() + "/" + fimPeriodoReal.getYear();

                // Se o período calculado ainda não existe fisicamente no banco, cria e salva na hora
                if (periodoReal == null) {
                    periodoReal = new PeriodoAquisitivo();
                    periodoReal.setServidor(servidor);
                    periodoReal.setAnoReferencia(fimPeriodoReal.getYear());
                    periodoReal.setDataInicio(dataInicioLoop);
                    periodoReal.setDataFim(fimPeriodoReal);
                    periodoReal.setSaldoDias(saldo);

                    periodoReal = periodoAquisitivoRepository.save(periodoReal);
                    periodosNoBanco.add(periodoReal);
                } else if (periodoReal.getSaldoDias() == null) {
                    periodoReal.setSaldoDias(saldo);
                    periodoReal = periodoAquisitivoRepository.save(periodoReal);
                }

                PeriodoAquisitivoDTO dto = new PeriodoAquisitivoDTO();
                dto.setId(periodoReal.getId());
                dto.setReferencia(refCalculada);
                dto.setDataInicio(dataInicioLoop);
                dto.setDataFim(fimPeriodoReal);
                dto.setSaldoDias(saldo);

                // Alinhado ao Art. 79 (LC 58/2003): janela concessiva de 24 meses após fim da aquisição, alerta no 23º mês
                if (hoje.isBefore(fimPeriodoReal)) {
                    dto.setStatus("Em Andamento");
                } else if (hoje.isAfter(fimPeriodoReal.plusMonths(24)) || hoje.isEqual(fimPeriodoReal.plusMonths(24))) {
                    dto.setStatus("Acumulada / Vencida");
                } else if (hoje.isAfter(fimPeriodoReal.plusMonths(23)) || hoje.isEqual(fimPeriodoReal.plusMonths(23))) {
                    dto.setStatus("Vencendo (Art. 79)");
                } else {
                    dto.setStatus("Disponível");
                }

                if (!dto.getStatus().equals("Em Andamento")) {
                    periodos.add(dto);
                }
            }

            inicioPeriodoAtual = fimPeriodoReal.plusDays(1);
        }

        periodos.sort((p1, p2) -> p1.getDataInicio().compareTo(p2.getDataInicio()));
        return periodos;
    }
}