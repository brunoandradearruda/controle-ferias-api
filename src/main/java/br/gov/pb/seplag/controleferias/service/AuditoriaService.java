package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.AuditoriaEvento;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.Usuario;
import br.gov.pb.seplag.controleferias.dto.AuditoriaEventoResponse;
import br.gov.pb.seplag.controleferias.repository.AuditoriaEventoRepository;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuditoriaService {

    private final AuditoriaEventoRepository auditoriaRepository;
    private final ServidorRepository servidorRepository;

    @Transactional
    public void registrar(
            String modulo,
            String acao,
            String entidade,
            Long entidadeId,
            String resumo,
            String detalhes) {

        String atorLogin = "SISTEMA";
        String atorRole = "SISTEMA";

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() != null) {
            Object principal = auth.getPrincipal();
            if (principal instanceof Usuario usuario) {
                atorLogin = usuario.getLogin();
                atorRole = usuario.getRole() != null ? usuario.getRole().name() : "USUARIO";
            } else if (!"anonymousUser".equals(String.valueOf(principal))) {
                atorLogin = auth.getName();
            }
        }

        registrarComAtor(atorLogin, null, atorRole, modulo, acao, entidade, entidadeId, resumo, detalhes);
    }

    @Transactional
    public void registrarComAtor(
            String atorLogin,
            String atorNomeInformado,
            String atorRole,
            String modulo,
            String acao,
            String entidade,
            Long entidadeId,
            String resumo,
            String detalhes) {

        String loginLimpo = (atorLogin != null && !atorLogin.isBlank()) ? atorLogin.trim() : "SISTEMA";
        String nomeResolvido = atorNomeInformado;

        if ((nomeResolvido == null || nomeResolvido.isBlank()) && !"SISTEMA".equals(loginLimpo)) {
            nomeResolvido = servidorRepository.findByMatricula(loginLimpo)
                    .map(Servidor::getNome)
                    .orElse(loginLimpo);
        }

        AuditoriaEvento evento = new AuditoriaEvento();
        evento.setCriadoEm(LocalDateTime.now());
        evento.setAtorLogin(truncar(loginLimpo, 100));
        evento.setAtorNome(truncar(nomeResolvido != null ? nomeResolvido : loginLimpo, 255));
        evento.setAtorRole(truncar(atorRole != null ? atorRole : "SISTEMA", 30));
        evento.setModulo(truncar(modulo, 40));
        evento.setAcao(truncar(acao, 60));
        evento.setEntidade(truncar(entidade, 60));
        evento.setEntidadeId(entidadeId);
        evento.setResumo(truncar(resumo, 500));
        evento.setDetalhes(detalhes != null && !detalhes.isBlank() ? detalhes.trim() : null);

        auditoriaRepository.save(evento);
    }

    @Transactional(readOnly = true)
    public List<AuditoriaEventoResponse> listarEventos(
            String modulo,
            String acao,
            String ator,
            LocalDate dataInicio,
            LocalDate dataFim,
            String busca,
            Integer limite) {

        int tamanho = (limite == null || limite <= 0) ? 500 : Math.min(limite, 2000);
        List<AuditoriaEvento> recentes = auditoriaRepository.findAllByOrderByCriadoEmDesc(
                PageRequest.of(0, tamanho)
        );

        String modNorm = normalizar(modulo);
        String acaoNorm = normalizar(acao);
        String atorNorm = normalizar(ator);
        String buscaNorm = normalizar(busca);

        return recentes.stream()
                .filter(e -> modNorm == null || modNorm.equalsIgnoreCase(e.getModulo()))
                .filter(e -> acaoNorm == null || acaoNorm.equalsIgnoreCase(e.getAcao()))
                .filter(e -> atorNorm == null
                        || contem(e.getAtorLogin(), atorNorm)
                        || contem(e.getAtorNome(), atorNorm))
                .filter(e -> dataInicio == null || !e.getCriadoEm().toLocalDate().isBefore(dataInicio))
                .filter(e -> dataFim == null || !e.getCriadoEm().toLocalDate().isAfter(dataFim))
                .filter(e -> buscaNorm == null
                        || contem(e.getResumo(), buscaNorm)
                        || contem(e.getDetalhes(), buscaNorm)
                        || contem(e.getAtorLogin(), buscaNorm)
                        || contem(e.getAtorNome(), buscaNorm)
                        || contem(e.getAcao(), buscaNorm)
                        || contem(e.getEntidade(), buscaNorm))
                .map(AuditoriaEventoResponse::new)
                .toList();
    }

    private String normalizar(String valor) {
        return (valor == null || valor.isBlank()) ? null : valor.trim().toLowerCase(Locale.ROOT);
    }

    private boolean contem(String campo, String termoLower) {
        return campo != null && campo.toLowerCase(Locale.ROOT).contains(termoLower);
    }

    private String truncar(String texto, int max) {
        if (texto == null) return "";
        String limpo = texto.trim();
        return limpo.length() <= max ? limpo : limpo.substring(0, max);
    }
}
