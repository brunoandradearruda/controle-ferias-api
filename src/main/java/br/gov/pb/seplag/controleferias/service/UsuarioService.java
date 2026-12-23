package br.gov.pb.seplag.controleferias.service;

import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.domain.Usuario;
import br.gov.pb.seplag.controleferias.dto.UsuarioCreateRequest;
import br.gov.pb.seplag.controleferias.dto.UsuarioResponse;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UsuarioService {

    private static final int TAMANHO_MINIMO_SENHA = 6;

    private final UsuarioRepository usuarioRepository;
    private final ServidorRepository servidorRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditoriaService auditoriaService;

    @Transactional(readOnly = true)
    public List<UsuarioResponse> listarTodos() {
        Map<String, Servidor> servidoresPorMatricula = servidorRepository.findAll().stream()
                .filter(s -> s.getMatricula() != null && !s.getMatricula().isBlank())
                .collect(Collectors.toMap(
                        s -> s.getMatricula().trim(),
                        Function.identity(),
                        (primeiro, segundo) -> primeiro
                ));

        return usuarioRepository.findAll().stream()
                .sorted(Comparator.comparing(Usuario::getId))
                .map(u -> UsuarioResponse.from(u, servidoresPorMatricula.get(u.getLogin().trim())))
                .toList();
    }

    @Transactional
    public UsuarioResponse criarUsuario(UsuarioCreateRequest request) {
        if (request.login() == null || request.login().isBlank()) {
            throw new IllegalArgumentException("A matrícula/login é obrigatória.");
        }
        String loginLimpo = request.login().trim();

        validarSenhaForte(request.senha(), "A senha inicial");

        if (request.role() == null) {
            throw new IllegalArgumentException("O perfil de acesso é obrigatório.");
        }

        if (usuarioRepository.existsByLogin(loginLimpo)) {
            throw new IllegalArgumentException("Já existe um usuário cadastrado com esta matrícula.");
        }

        Usuario novoUsuario = new Usuario();
        novoUsuario.setLogin(loginLimpo);
        novoUsuario.setSenha(passwordEncoder.encode(request.senha()));
        novoUsuario.setRole(request.role());
        novoUsuario.setAtivo(true);

        Usuario salvo = usuarioRepository.save(novoUsuario);
        Servidor servidorVinculado = servidorRepository.findByMatricula(loginLimpo).orElse(null);

        registrarAuditoria(
                "USUARIO",
                "CRIAR_USUARIO",
                "Usuario",
                salvo.getId(),
                String.format("Conta criada: %s (Perfil %s)", salvo.getLogin(), salvo.getRole()),
                servidorVinculado != null ? "Servidor vinculado: " + servidorVinculado.getNome() : null
        );

        return UsuarioResponse.from(salvo, servidorVinculado);
    }

    @Transactional
    public UsuarioResponse atualizarRole(Long id, UserRole novaRole, String loginAutenticado) {
        if (novaRole == null) {
            throw new IllegalArgumentException("Informe o novo perfil de acesso.");
        }

        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado."));

        if (usuario.getLogin().equals(loginAutenticado) && novaRole != UserRole.ADMIN) {
            throw new IllegalArgumentException("Você não pode remover seu próprio perfil de Administrador.");
        }

        if (usuario.getRole() == UserRole.ADMIN
                && novaRole != UserRole.ADMIN
                && usuario.isEnabled()
                && usuarioRepository.countByRoleAndAtivoTrue(UserRole.ADMIN) <= 1) {
            throw new IllegalArgumentException("Não é possível rebaixar o único Administrador ativo do sistema.");
        }

        UserRole roleAnterior = usuario.getRole();
        usuario.setRole(novaRole);
        Usuario salvo = usuarioRepository.save(usuario);
        Servidor servidorVinculado = servidorRepository.findByMatricula(salvo.getLogin()).orElse(null);

        registrarAuditoria(
                "USUARIO",
                "ALTERAR_PERFIL_USUARIO",
                "Usuario",
                salvo.getId(),
                String.format("Perfil alterado para %s: %s -> %s", salvo.getLogin(), roleAnterior, novaRole),
                null
        );

        return UsuarioResponse.from(salvo, servidorVinculado);
    }

    @Transactional
    public UsuarioResponse alterarStatus(Long id, Boolean ativo, String loginAutenticado) {
        if (ativo == null) {
            throw new IllegalArgumentException("Informe o status desejado (ativo/inativo).");
        }

        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado."));

        if (!ativo && usuario.getLogin().equals(loginAutenticado)) {
            throw new IllegalArgumentException("Você não pode desativar o seu próprio acesso.");
        }

        if (!ativo
                && usuario.getRole() == UserRole.ADMIN
                && usuario.isEnabled()
                && usuarioRepository.countByRoleAndAtivoTrue(UserRole.ADMIN) <= 1) {
            throw new IllegalArgumentException("Não é possível desativar o único Administrador ativo do sistema.");
        }

        usuario.setAtivo(ativo);
        Usuario salvo = usuarioRepository.save(usuario);
        Servidor servidorVinculado = servidorRepository.findByMatricula(salvo.getLogin()).orElse(null);

        registrarAuditoria(
                "USUARIO",
                "ALTERAR_STATUS_USUARIO",
                "Usuario",
                salvo.getId(),
                String.format("Conta %s: %s", Boolean.TRUE.equals(ativo) ? "ativada" : "desativada", salvo.getLogin()),
                null
        );

        return UsuarioResponse.from(salvo, servidorVinculado);
    }

    @Transactional
    public void resetarSenha(Long id, String novaSenha) {
        validarSenhaForte(novaSenha, "A nova senha");

        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado."));

        usuario.setSenha(passwordEncoder.encode(novaSenha));
        usuarioRepository.save(usuario);

        registrarAuditoria(
                "USUARIO",
                "RESETAR_SENHA",
                "Usuario",
                usuario.getId(),
                "Senha redefinida administrativamente para matrícula " + usuario.getLogin(),
                null
        );
    }

    @Transactional
    public void alterarPropriaSenha(String loginAutenticado, String senhaAtual, String novaSenha) {
        if (senhaAtual == null || senhaAtual.isBlank()) {
            throw new IllegalArgumentException("Informe a senha atual.");
        }
        validarSenhaForte(novaSenha, "A nova senha");

        Usuario usuario = usuarioRepository.findFirstByLogin(loginAutenticado)
                .orElseThrow(() -> new IllegalArgumentException("Usuário autenticado não encontrado."));

        if (!passwordEncoder.matches(senhaAtual, usuario.getSenha())) {
            throw new IllegalArgumentException("A senha atual informada está incorreta.");
        }

        if (passwordEncoder.matches(novaSenha, usuario.getSenha())) {
            throw new IllegalArgumentException("A nova senha deve ser diferente da senha atual.");
        }

        usuario.setSenha(passwordEncoder.encode(novaSenha));
        usuarioRepository.save(usuario);

        registrarAuditoria(
                "USUARIO",
                "ALTERAR_PROPRIA_SENHA",
                "Usuario",
                usuario.getId(),
                "Usuário alterou a própria senha (" + usuario.getLogin() + ")",
                null
        );
    }

    private void registrarAuditoria(String modulo, String acao, String entidade, Long entidadeId, String resumo, String detalhes) {
        if (auditoriaService != null) {
            auditoriaService.registrar(modulo, acao, entidade, entidadeId, resumo, detalhes);
        }
    }

    private void validarSenhaForte(String senha, String rotulo) {
        if (senha == null || senha.trim().length() < TAMANHO_MINIMO_SENHA) {
            throw new IllegalArgumentException(
                    rotulo + " deve conter no mínimo " + TAMANHO_MINIMO_SENHA + " caracteres."
            );
        }
    }
}
