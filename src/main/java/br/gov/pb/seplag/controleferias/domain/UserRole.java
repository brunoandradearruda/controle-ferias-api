package br.gov.pb.seplag.controleferias.domain;

public enum UserRole {
    ADMIN("admin"),       // CGGP / RH - Acesso Total
    CHEFIA("chefia"),     // Gestor do Setor - Aprova/Rejeita férias da própria lotação
    SERVIDOR("servidor"); // Servidor Comum - Só vê a própria ficha

    private String role;

    UserRole(String role) {
        this.role = role;
    }

    public String getRole() {
        return role;
    }
}