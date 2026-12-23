package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.SolicitacaoFerias;
import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.domain.Usuario;
import br.gov.pb.seplag.controleferias.dto.AlertaFeriasDTO;
import br.gov.pb.seplag.controleferias.repository.PeriodoAquisitivoRepository;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.SolicitacaoFeriasRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class EscopoAcessoService {

    private final ServidorRepository servidorRepository;
    private final PeriodoAquisitivoRepository periodoRepository;
    private final SolicitacaoFeriasRepository solicitacaoRepository;

    public record ContextoUsuario(
            String login,
            UserRole role,
            Long servidorId,
            String lotacao,
            String nomeExibicao
    ) {
        public boolean isAdmin() {
            return role == UserRole.ADMIN;
        }

        public boolean isChefia() {
            return role == UserRole.CHEFIA;
        }

        public boolean isServidor() {
            return role == UserRole.SERVIDOR;
        }
    }

    public Optional<ContextoUsuario> obterContextoAtual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof Usuario usuario)) {
            return Optional.empty();
        }
        return Optional.of(resolverContexto(usuario));
    }

    public ContextoUsuario resolverContexto(Usuario usuario) {
        String login = usuario.getLogin() != null ? usuario.getLogin().trim() : "";
        Optional<Servidor> servidorOpt = login.isBlank()
                ? Optional.empty()
                : servidorRepository.findByMatricula(login);

        Long servidorId = servidorOpt.map(Servidor::getId).orElse(null);
        String lotacao = servidorOpt.map(Servidor::getLotacao).orElse(null);
        String nomeExibicao = servidorOpt.map(Servidor::getNome).orElse(login);

        return new ContextoUsuario(login, usuario.getRole(), servidorId, lotacao, nomeExibicao);
    }

    public boolean podeAcessarServidor(Servidor servidor) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty()) return true;
        return podeAcessarServidor(ctxOpt.get(), servidor);
    }

    private boolean podeAcessarServidor(ContextoUsuario ctx, Servidor servidor) {
        if (ctx.isAdmin()) return true;
        if (servidor == null) return false;

        if (ctx.isServidor()) {
            if (ctx.servidorId() != null && servidor.getId() != null) {
                return ctx.servidorId().equals(servidor.getId());
            }
            return servidor.getMatricula() != null
                    && servidor.getMatricula().trim().equalsIgnoreCase(ctx.login());
        }

        if (ctx.isChefia()) {
            if (ctx.lotacao() == null || ctx.lotacao().isBlank()) return false;
            return servidor.getLotacao() != null
                    && servidor.getLotacao().trim().equalsIgnoreCase(ctx.lotacao().trim());
        }

        return false;
    }

    public void validarAcessoServidor(Servidor servidor) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty()) return;
        ContextoUsuario ctx = ctxOpt.get();
        if (!podeAcessarServidor(ctx, servidor)) {
            if (ctx.isChefia() && (ctx.lotacao() == null || ctx.lotacao().isBlank())) {
                throw new AccessDeniedException(
                        "Acesso negado: sua conta de Chefia não possui lotação vinculada no cadastro de servidores."
                );
            }
            throw new AccessDeniedException(
                    "Acesso negado (LGPD): seu perfil não tem permissão para consultar ou alterar dados deste servidor."
            );
        }
    }

    public void validarAcessoServidorPorId(Long servidorId) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty() || ctxOpt.get().isAdmin()) return;

        Servidor servidor = servidorRepository.findById(servidorId)
                .orElseThrow(() -> new AccessDeniedException("Acesso negado: servidor fora do seu escopo de visualização."));
        validarAcessoServidor(servidor);
    }

    public void validarAcessoPeriodoPorId(Long periodoId) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty() || ctxOpt.get().isAdmin()) return;

        PeriodoAquisitivo periodo = periodoRepository.findById(periodoId)
                .orElseThrow(() -> new AccessDeniedException("Acesso negado: período fora do seu escopo."));
        validarAcessoServidor(periodo.getServidor());
    }

    public void validarAcessoSolicitacaoPorId(Long solicitacaoId) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty() || ctxOpt.get().isAdmin()) return;

        SolicitacaoFerias solicitacao = solicitacaoRepository.findById(solicitacaoId)
                .orElseThrow(() -> new AccessDeniedException("Acesso negado: solicitação fora do seu escopo."));
        Servidor servidor = solicitacao.getPeriodoAquisitivo() != null
                ? solicitacao.getPeriodoAquisitivo().getServidor()
                : null;
        validarAcessoServidor(servidor);
    }

    public void validarAcessoSolicitacoesEmLote(List<Long> solicitacaoIds) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty() || ctxOpt.get().isAdmin() || solicitacaoIds == null) return;

        for (Long id : solicitacaoIds) {
            validarAcessoSolicitacaoPorId(id);
        }
    }

    public List<Servidor> filtrarServidores(List<Servidor> lista) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty() || ctxOpt.get().isAdmin()) return lista;
        ContextoUsuario ctx = ctxOpt.get();
        return lista.stream()
                .filter(s -> podeAcessarServidor(ctx, s))
                .toList();
    }

    public List<PeriodoAquisitivo> filtrarPeriodos(List<PeriodoAquisitivo> lista) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty() || ctxOpt.get().isAdmin()) return lista;
        ContextoUsuario ctx = ctxOpt.get();
        return lista.stream()
                .filter(p -> p != null && podeAcessarServidor(ctx, p.getServidor()))
                .toList();
    }

    public List<SolicitacaoFerias> filtrarSolicitacoes(List<SolicitacaoFerias> lista) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty() || ctxOpt.get().isAdmin()) return lista;
        ContextoUsuario ctx = ctxOpt.get();
        return lista.stream()
                .filter(s -> s != null
                        && s.getPeriodoAquisitivo() != null
                        && podeAcessarServidor(ctx, s.getPeriodoAquisitivo().getServidor()))
                .toList();
    }

    public List<AlertaFeriasDTO> filtrarAlertas(List<AlertaFeriasDTO> lista) {
        Optional<ContextoUsuario> ctxOpt = obterContextoAtual();
        if (ctxOpt.isEmpty() || ctxOpt.get().isAdmin()) return lista;
        ContextoUsuario ctx = ctxOpt.get();

        if (ctx.isServidor()) {
            return lista.stream()
                    .filter(a -> a.matricula() != null && a.matricula().trim().equalsIgnoreCase(ctx.login()))
                    .toList();
        }
        if (ctx.isChefia()) {
            if (ctx.lotacao() == null || ctx.lotacao().isBlank()) return List.of();
            String lot = ctx.lotacao().trim();
            return lista.stream()
                    .filter(a -> a.lotacao() != null && a.lotacao().trim().equalsIgnoreCase(lot))
                    .toList();
        }
        return List.of();
    }
}
