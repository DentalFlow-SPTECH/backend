package dental.flow.api.boot.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.junit.jupiter.api.Assertions.*;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void shouldMapSecurityErrorsWithoutLeakingDetails() {
        ResponseEntity<ErrorResponse> forbidden = handler.handleAccessDenied(new AccessDeniedException("clínica 99"));
        assertEquals(403, forbidden.getStatusCode().value());
        assertEquals("AUTH002", forbidden.getBody().code());
        assertNull(forbidden.getBody().cause());

        assertEquals(401, handler.handleAuthentication(new BadCredentialsException("x")).getStatusCode().value());
    }

    @Test
    void shouldSendRetryAfterWhenLocked() {
        ResponseEntity<ErrorResponse> locked = handler.handleAuthenticationFailed(
                new AuthenticationFailedException(Failures.TOO_MANY_ATTEMPTS, 120));
        assertEquals(429, locked.getStatusCode().value());
        assertEquals("120", locked.getHeaders().getFirst("Retry-After"));

        ResponseEntity<ErrorResponse> invalid = handler.handleAuthenticationFailed(
                new AuthenticationFailedException(Failures.INVALID_CREDENTIALS));
        assertEquals(401, invalid.getStatusCode().value());
        assertNull(invalid.getHeaders().getFirst("Retry-After"));
    }

    @Test
    void shouldMapRequestErrors() throws Exception {
        assertEquals(400, handler.handleBadParameter(new MissingServletRequestParameterException("year", "int")).getStatusCode().value());
        assertEquals(404, handler.handleNoResource(new NoResourceFoundException(HttpMethod.GET, "/x", "x")).getStatusCode().value());
        assertEquals(405, handler.handleMethod(new HttpRequestMethodNotSupportedException("DELETE")).getStatusCode().value());
    }

    @Test
    void shouldHideInternalMessages() {
        ResponseEntity<ErrorResponse> generic = handler.handleGenericException(new IllegalStateException("SQL secreto"));
        assertEquals(500, generic.getStatusCode().value());
        assertEquals("Erro interno inesperado.", generic.getBody().message());
        assertNull(generic.getBody().cause());

        ResponseEntity<ErrorResponse> database = handler.handleApiException(
                new DatabaseException(Failures.DATABASE_ERROR, "Falha ao salvar.", new RuntimeException("Duplicate entry 'x'")));
        assertEquals(500, database.getStatusCode().value());
        assertNull(database.getBody().cause());

        ResponseEntity<ErrorResponse> business = handler.handleApiException(new BusinessException(Failures.BUSINESS_FAILURE, "Regra"));
        assertEquals(422, business.getStatusCode().value());
        assertEquals("Regra", business.getBody().message());
    }
}
