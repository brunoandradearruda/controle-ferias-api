package br.gov.pb.seplag.controleferias.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;

@Entity
@Table(name = "solicitacao_ferias")
@Getter
@Setter
public class SolicitacaoFerias {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "periodo_aquisitivo_id")
    private PeriodoAquisitivo periodoAquisitivo;

    // ---> NOVO: Define se o servidor vai sair para descanso ou se vendeu os dias <---
    @Enumerated(EnumType.STRING)
    @Column(name = "modalidade", nullable = false)
    private ModalidadeFerias modalidade = ModalidadeFerias.GOZO;

    // Nas férias indenizadas, essa data ficará nula
    private LocalDate dataInicioGozo;

    private Integer diasSolicitados;
    private Boolean abonoPecuniario;
    private String status;
    private String numeroPbdoc;

    @Column(name = "chefe_imediato", length = 150)
    private String chefeImediato;

    @Column(name = "anexo_autorizacao_nome", length = 255)
    private String anexoAutorizacaoNome;

    @Column(name = "anexo_autorizacao_tamanho")
    private Long anexoAutorizacaoTamanho;

    // Rastreabilidade de interrupção (Art. 81 - LC 58/2003)
    @Column(name = "data_interrupcao")
    private LocalDate dataInterrupcao;

    @Column(name = "dias_efetivamente_gozados")
    private Integer diasEfetivamenteGozados;

    @Column(name = "dias_devolvidos")
    private Integer diasDevolvidos;

    @Column(name = "motivo_interrupcao", columnDefinition = "TEXT")
    private String motivoInterrupcao;

    @Column(name = "pbdoc_interrupcao", length = 100)
    private String pbdocInterrupcao;
}