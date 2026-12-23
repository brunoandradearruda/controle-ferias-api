package br.gov.pb.seplag.controleferias.controller;

import br.gov.pb.seplag.controleferias.dto.OcorrenciaPeriodoRequest;
import br.gov.pb.seplag.controleferias.service.PeriodoAquisitivoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/periodos/{periodoId}")
@RequiredArgsConstructor
public class OcorrenciaPeriodoController {

    private final PeriodoAquisitivoService periodoService;

    @PostMapping("/suspender")
    public ResponseEntity<?> suspenderCiclo(
            @PathVariable Long periodoId,
            @Valid @RequestBody OcorrenciaPeriodoRequest request) {
        try {
            periodoService.suspenderCiclo(
                    periodoId,
                    request.dataEvento(),
                    request.numeroPbdoc(),
                    request.justificativa()
            );
            return ResponseEntity.ok("✅ Ciclo de aquisição suspenso com sucesso!");
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping("/retomar")
    public ResponseEntity<?> retomarCiclo(
            @PathVariable Long periodoId,
            @Valid @RequestBody OcorrenciaPeriodoRequest request) {
        try {
            periodoService.retomarCiclo(
                    periodoId,
                    request.dataEvento(),
                    request.numeroPbdoc(),
                    request.justificativa()
            );
            return ResponseEntity.ok("✅ Ciclo de aquisição retomado. Nova data calculada!");
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}