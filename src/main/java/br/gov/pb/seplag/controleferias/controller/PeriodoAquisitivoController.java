package br.gov.pb.seplag.controleferias.controller;

import br.gov.pb.seplag.controleferias.domain.PeriodoAquisitivo;
import br.gov.pb.seplag.controleferias.dto.PeriodoAquisitivoResponse;
import br.gov.pb.seplag.controleferias.service.EscopoAcessoService;
import br.gov.pb.seplag.controleferias.service.PeriodoAquisitivoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/periodos")
@RequiredArgsConstructor
public class PeriodoAquisitivoController {

    private final PeriodoAquisitivoService periodoService;
    private final EscopoAcessoService escopoAcessoService;

    @GetMapping
    public ResponseEntity<List<PeriodoAquisitivoResponse>> listarTodos() {
        List<PeriodoAquisitivo> periodos = escopoAcessoService.filtrarPeriodos(periodoService.listarTodos());
        List<PeriodoAquisitivoResponse> response = periodos.stream()
                .map(PeriodoAquisitivoResponse::new)
                .toList();

        return ResponseEntity.ok(response);
    }
}