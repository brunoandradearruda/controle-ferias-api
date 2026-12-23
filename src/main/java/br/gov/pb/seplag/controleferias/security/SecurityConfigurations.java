package br.gov.pb.seplag.controleferias.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfigurations {

    @Autowired
    private SecurityFilter securityFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.setCharacterEncoding("UTF-8");
                            response.getWriter().write("{\"message\":\"Sessão expirada ou credenciais ausentes. Faça login novamente.\"}");
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.setCharacterEncoding("UTF-8");
                            response.getWriter().write("{\"message\":\"Acesso negado: seu perfil não possui permissão para esta operação.\"}");
                        })
                )
                .authorizeHttpRequests(req -> {
                    // 1. Pre-flight CORS, healthcheck e autenticação pública (exceto /me que exige token válido)
                    req.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
                    req.requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll();
                    req.requestMatchers(HttpMethod.GET, "/api/v1/auth/me").authenticated();
                    req.requestMatchers("/api/v1/auth/login", "/api/v1/auth/setup").permitAll();

                    // 2. Troca da própria senha (qualquer usuário autenticado), gestão de contas e trilha de auditoria (somente ADMIN)
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/usuarios/minha-senha").authenticated();
                    req.requestMatchers("/api/v1/usuarios/**").hasRole("ADMIN");
                    req.requestMatchers("/api/v1/auditoria/**").hasRole("ADMIN");

                    // 3. Gestão cadastral, desligamentos, passivo, afastamentos e ocorrências: apenas ADMIN (RH/CGGP)
                    req.requestMatchers("/api/v1/servidores/importacao-lote/**").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.POST, "/api/v1/servidores").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/servidores/remanejar-lote").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/servidores/{id}").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/servidores/{id}/inativar").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/servidores/{id}/reativar").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.POST, "/api/v1/servidores/{id}/periodos-acumulados").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.POST, "/api/v1/servidores/{id}/afastamentos").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.POST, "/api/v1/servidores/{id}/importar-codata/**").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.POST, "/api/v1/servidores/{id}/mock-historico").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.POST, "/api/v1/periodos/{periodoId}/suspender").hasRole("ADMIN");
                    req.requestMatchers(HttpMethod.POST, "/api/v1/periodos/{periodoId}/retomar").hasRole("ADMIN");

                    // 4. Agendamento (ADMIN, CHEFIA ou SERVIDOR no próprio período), anexo, deferimento e interrupção (ADMIN ou CHEFIA)
                    req.requestMatchers(HttpMethod.POST, "/api/v1/periodos/{periodoId}/solicitacoes").hasAnyRole("ADMIN", "CHEFIA", "SERVIDOR");
                    req.requestMatchers(HttpMethod.POST, "/api/v1/solicitacoes/{id}/anexo-autorizacao").hasAnyRole("ADMIN", "CHEFIA");
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/solicitacoes/aprovar-lote").hasAnyRole("ADMIN", "CHEFIA");
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/solicitacoes/{id}").hasAnyRole("ADMIN", "CHEFIA");
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/solicitacoes/{id}/aprovar").hasAnyRole("ADMIN", "CHEFIA");
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/solicitacoes/{id}/rejeitar").hasAnyRole("ADMIN", "CHEFIA");
                    req.requestMatchers(HttpMethod.PUT, "/api/v1/solicitacoes/{id}/interromper").hasAnyRole("ADMIN", "CHEFIA");

                    // 4. Demais consultas exigem apenas usuário autenticado
                    req.anyRequest().authenticated();
                })
                .addFilterBefore(securityFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}