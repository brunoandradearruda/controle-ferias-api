package br.gov.pb.seplag.controleferias.dto;

public record AlterarSenhaRequest(
        String senhaAtual,
        String novaSenha
) {}
