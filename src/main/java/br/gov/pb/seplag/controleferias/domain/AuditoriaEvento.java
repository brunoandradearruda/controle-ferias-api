package br.gov.pb.seplag.controleferias.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "auditoria_evento")
@Getter
@Setter
public class AuditoriaEvento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    @Column(name = "ator_login", nullable = false, length = 100, updatable = false)
    private String atorLogin;

    @Column(name = "ator_nome", length = 255, updatable = false)
    private String atorNome;

    @Column(name = "ator_role", length = 30, updatable = false)
    private String atorRole;

    @Column(nullable = false, length = 40, updatable = false)
    private String modulo;

    @Column(nullable = false, length = 60, updatable = false)
    private String acao;

    @Column(nullable = false, length = 60, updatable = false)
    private String entidade;

    @Column(name = "entidade_id", updatable = false)
    private Long entidadeId;

    @Column(nullable = false, length = 500, updatable = false)
    private String resumo;

    @Column(columnDefinition = "TEXT", updatable = false)
    private String detalhes;
}
