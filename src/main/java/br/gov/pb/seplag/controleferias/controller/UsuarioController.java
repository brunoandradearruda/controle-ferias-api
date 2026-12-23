package br.gov.pb.seplag.controleferias.controller;

import br.gov.pb.seplag.controleferias.dto.*;
import br.gov.pb.seplag.controleferias.service.UsuarioService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/usuarios")
@RequiredArgsConstructor
public class UsuarioController {

    private final UsuarioService usuarioService;

    @GetMapping
    public ResponseEntity<List<UsuarioResponse>> listarTodos() {
        return ResponseEntity.ok(usuarioService.listarTodos());
    }

    @PostMapping
    public ResponseEntity<?> criar(@Valid @RequestBody UsuarioCreateRequest request) {
        try {
            UsuarioResponse criado = usuarioService.criarUsuario(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(criado);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PutMapping("/{id}/role")
    public ResponseEntity<?> atualizarRole(
            @PathVariable Long id,
            @RequestBody UsuarioRoleUpdateRequest request,
            Authentication authentication) {
        try {
            UsuarioResponse atualizado = usuarioService.atualizarRole(id, request.role(), authentication.getName());
            return ResponseEntity.ok(atualizado);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<?> alterarStatus(
            @PathVariable Long id,
            @RequestBody UsuarioStatusUpdateRequest request,
            Authentication authentication) {
        try {
            UsuarioResponse atualizado = usuarioService.alterarStatus(id, request.ativo(), authentication.getName());
            return ResponseEntity.ok(atualizado);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PutMapping("/{id}/resetar-senha")
    public ResponseEntity<?> resetarSenha(
            @PathVariable Long id,
            @RequestBody UsuarioResetSenhaRequest request) {
        try {
            usuarioService.resetarSenha(id, request.novaSenha());
            return ResponseEntity.ok(Map.of("message", "Senha redefinida com sucesso."));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PutMapping("/minha-senha")
    public ResponseEntity<?> alterarPropriaSenha(
            @RequestBody AlterarSenhaRequest request,
            Authentication authentication) {
        try {
            usuarioService.alterarPropriaSenha(
                    authentication.getName(),
                    request.senhaAtual(),
                    request.novaSenha()
            );
            return ResponseEntity.ok(Map.of("message", "Senha alterada com sucesso."));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}
