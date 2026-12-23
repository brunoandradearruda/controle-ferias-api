package br.gov.pb.seplag.controleferias.dto;

import java.time.LocalDate;

public record InterrupcaoFeriasRequest(
        LocalDate dataInterrupcao,
        String motivoInterrupcao,
        String pbdocInterrupcao,
        String hipoteseLegal,
        String autoridadeDeclarante
) {}
