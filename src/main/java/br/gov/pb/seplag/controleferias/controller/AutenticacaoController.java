package br.gov.pb.seplag.controleferias.controller;

import br.gov.pb.seplag.controleferias.domain.Servidor;
import br.gov.pb.seplag.controleferias.domain.UserRole;
import br.gov.pb.seplag.controleferias.domain.Usuario;
import br.gov.pb.seplag.controleferias.repository.ServidorRepository;
import br.gov.pb.seplag.controleferias.repository.UsuarioRepository;
import br.gov.pb.seplag.controleferias.security.TokenService;
import br.gov.pb.seplag.controleferias.service.AuditoriaService;
import br.gov.pb.seplag.controleferias.service.EscopoAcessoService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AutenticacaoController {

    @Autowired
    private AuthenticationManager manager;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private UsuarioRepository repository;

    @Autowired
    private ServidorRepository servidorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuditoriaService auditoriaService;

    @Autowired
    private EscopoAcessoService escopoAcessoService;

    @Value("${app.dev.enable-dev-endpoints:false}")
    private boolean devEndpointsEnabled;

    public record AutenticacaoDTO(
            @NotBlank(message = "Informe o login (matrícula).") String login,
            @NotBlank(message = "Informe a senha.") String senha
    ) {}

    public record TokenJWTDTO(
            String token,
            String role,
            String nome,
            String login,
            Long servidorId,
            String lotacao
    ) {}

    public record PerfilAtualDTO(
            String login,
            String role,
            String nome,
            Long servidorId,
            String lotacao
    ) {}

    // Rota provisória de setup local — bloqueada quando app.dev.enable-dev-endpoints=false
    @GetMapping("/setup")
    public ResponseEntity<String> criarAdmin() {
        if (!devEndpointsEnabled) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Endpoint indisponível neste ambiente.");
        }

        if (repository.findByLogin("184.351-6") == null) {
            Usuario admin = new Usuario();
            admin.setLogin("184.351-6");
            admin.setSenha(passwordEncoder.encode("123456"));
            admin.setRole(UserRole.ADMIN);

            repository.save(admin);
            return ResponseEntity.ok("✅ Usuário Mestre (184.351-6) criado com sucesso!");
        }
        return ResponseEntity.ok("O usuário Mestre já existe no banco!");
    }

    @PostMapping("/login")
    public ResponseEntity<TokenJWTDTO> efetuLogin(@Valid @RequestBody AutenticacaoDTO dados) {
        var authenticationToken = new UsernamePasswordAuthenticationToken(dados.login(), dados.senha());
        var authentication = manager.authenticate(authenticationToken);

        var usuarioLogado = (Usuario) authentication.getPrincipal();
        var tokenJWT = tokenService.gerarToken(usuarioLogado);

        var servidorOpt = servidorRepository.findByMatricula(usuarioLogado.getLogin());
        String nomeExibicao = servidorOpt.map(Servidor::getNome).orElse(usuarioLogado.getLogin());
        Long servidorId = servidorOpt.map(Servidor::getId).orElse(null);
        String lotacao = servidorOpt.map(Servidor::getLotacao).orElse(null);

        auditoriaService.registrarComAtor(
                usuarioLogado.getLogin(),
                nomeExibicao,
                usuarioLogado.getRole().name(),
                "AUTENTICACAO",
                "LOGIN_SUCESSO",
                "Usuario",
                usuarioLogado.getId(),
                "Autenticação realizada com sucesso (" + usuarioLogado.getRole().name() + ")",
                null
        );

        return ResponseEntity.ok(new TokenJWTDTO(
                tokenJWT,
                usuarioLogado.getRole().name(),
                nomeExibicao,
                usuarioLogado.getLogin(),
                servidorId,
                lotacao
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<PerfilAtualDTO> perfilAtual(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof Usuario usuario)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        var ctx = escopoAcessoService.resolverContexto(usuario);
        return ResponseEntity.ok(new PerfilAtualDTO(
                ctx.login(),
                ctx.role().name(),
                ctx.nomeExibicao(),
                ctx.servidorId(),
                ctx.lotacao()
        ));
    }
}