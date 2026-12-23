package br.gov.pb.seplag.controleferias.exception;

import br.gov.pb.seplag.controleferias.dto.ServidorCreateRequest;
import br.gov.pb.seplag.controleferias.dto.ServidorUpdateRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.LocalDate;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;

class GlobalExceptionHandlerTest {

    private static Validator validator;
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @BeforeAll
    static void setupValidator() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @Test
    void deveRetornar403ComMensagemLimpaParaAccessDenied() {
        var response = handler.handleAccessDenied(new AccessDeniedException("Acesso negado pela política LGPD."));
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(403, response.getBody().status());
        assertEquals("Acesso negado pela política LGPD.", response.getBody().message());
    }

    @Test
    void deveRetornar401ParaCredenciaisInvalidasEContaDesativada() {
        var badCred = handler.handleBadCredentials(new BadCredentialsException("Bad credentials"));
        assertEquals(HttpStatus.UNAUTHORIZED, badCred.getStatusCode());
        assertEquals("Matrícula ou senha incorretos.", badCred.getBody().message());

        var disabled = handler.handleDisabled(new DisabledException("User is disabled"));
        assertEquals(HttpStatus.UNAUTHORIZED, disabled.getStatusCode());
        assertTrue(disabled.getBody().message().contains("desativada"));
    }

    @Test
    void deveRetornar404ParaNoSuchElement() {
        var response = handler.handleNotFound(new NoSuchElementException("Servidor não encontrado."));
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals("Servidor não encontrado.", response.getBody().message());
    }

    @Test
    void deveRetornar409ParaConflitoDeIntegridadeSemVazarDetalhesDoBanco() {
        var response = handler.handleDataIntegrity(
                new DataIntegrityViolationException("duplicate key value violates unique constraint uk_servidor_matricula")
        );
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertFalse(response.getBody().message().contains("uk_servidor_matricula"));
        assertTrue(response.getBody().message().contains("integridade"));
    }

    @Test
    void deveRetornar413ParaArquivoAcimaDoLimite() {
        var response = handler.handleMaxUploadSize(new MaxUploadSizeExceededException(5 * 1024 * 1024));
        assertEquals(413, response.getStatusCode().value());
        assertTrue(response.getBody().message().contains("5 MB"));
    }

    @Test
    void deveRetornar500SeguroSemVazarStackTrace() {
        var response = handler.handleUnexpected(new RuntimeException("NullPointer interno sensível"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertFalse(response.getBody().message().contains("NullPointer"));
    }

    @Test
    void deveValidarServidorCreateRequestComBeanValidation() {
        var valido = new ServidorCreateRequest(
                "123.456-7",
                "Maria da Silva",
                "maria.silva@seplag.pb.gov.br",
                "(83) 99999-1234",
                "Analista de Gestão",
                "CGGP",
                LocalDate.now().minusYears(2),
                false
        );
        assertTrue(validator.validate(valido).isEmpty());

        var validoSemEmail = new ServidorCreateRequest(
                "123.456-7",
                "Maria da Silva",
                null,
                null,
                "Analista de Gestão",
                "CGGP",
                LocalDate.now().minusYears(2),
                false
        );
        assertTrue(validator.validate(validoSemEmail).isEmpty());

        var invalido = new ServidorCreateRequest(
                "12345",
                "AB",
                "email-invalido",
                null,
                "",
                "",
                LocalDate.now().plusDays(1),
                false
        );
        var violacoes = validator.validate(invalido);
        assertEquals(6, violacoes.size());
    }

    @Test
    void deveValidarServidorUpdateRequestSemCamposSensiveis() {
        var valido = new ServidorUpdateRequest(
                "200.100-1",
                "João Pereira",
                "joao.pereira@seplag.pb.gov.br",
                "(83) 98888-0000",
                "Técnico Administrativo",
                "CGTI",
                true
        );
        assertTrue(validator.validate(valido).isEmpty());

        var matriculaInvalida = new ServidorUpdateRequest(
                "INVALIDA",
                "João Pereira",
                "joao.pereira@seplag.pb.gov.br",
                null,
                "Técnico Administrativo",
                "CGTI",
                false
        );
        assertEquals(1, validator.validate(matriculaInvalida).size());
    }
}
