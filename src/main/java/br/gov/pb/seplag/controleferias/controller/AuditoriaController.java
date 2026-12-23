package br.gov.pb.seplag.controleferias.controller;

import br.gov.pb.seplag.controleferias.dto.AuditoriaEventoResponse;
import br.gov.pb.seplag.controleferias.service.AuditoriaService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/auditoria")
@RequiredArgsConstructor
public class AuditoriaController {

    private final AuditoriaService auditoriaService;

    @GetMapping
    public ResponseEntity<List<AuditoriaEventoResponse>> listar(
            @RequestParam(required = false) String modulo,
            @RequestParam(required = false) String acao,
            @RequestParam(required = false) String ator,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String busca,
            @RequestParam(required = false, defaultValue = "500") Integer limite) {

        return ResponseEntity.ok(
                auditoriaService.listarEventos(modulo, acao, ator, dataInicio, dataFim, busca, limite)
        );
    }
}
