package dental.flow.api.boot.exception;

import org.springframework.http.HttpStatus;

public enum Failures {

    DOMAIN_ERROR(
            "DMN001",
            HttpStatus.UNPROCESSABLE_ENTITY,
            "Violação de domínio"
    ),
    DATABASE_ERROR(
            "DTBS001",
            HttpStatus.INTERNAL_SERVER_ERROR,
            "Erro de banco de dados"
    ),
    BUSINESS_FAILURE(
            "BSN001",
            HttpStatus.UNPROCESSABLE_ENTITY,
            "Violação de regra de negócio"
    ),
    APPOINTMENT_CONFLICT(
            "AGD001",
            HttpStatus.CONFLICT,
            "A agenda do dentista já tem uma consulta nesse intervalo. Escolha outro horário."
    ),
    APPOINTMENT_UNAVAILABLE(
            "AGD002",
            HttpStatus.CONFLICT,
            "Escolha um horário disponível na jornada do dentista."
    ),
    CLAIM_CONFLICT(
            "CNV001",
            HttpStatus.CONFLICT,
            "Conflito ao registrar a cobrança do convênio."
    ),
    NOT_FOUND(
            "NFD001",
            HttpStatus.NOT_FOUND,
            "Recurso não encontrado"
    ),
    UNAUTHORIZED(
            "AUTH001",
            HttpStatus.UNAUTHORIZED,
            "Autenticação obrigatória."
    ),
    INVALID_CREDENTIALS(
            "AUTH003",
            HttpStatus.UNAUTHORIZED,
            "Usuário ou senha inválidos."
    ),
    TOO_MANY_ATTEMPTS(
            "AUTH004",
            HttpStatus.TOO_MANY_REQUESTS,
            "Muitas tentativas de entrada. Aguarde alguns minutos e tente de novo."
    ),
    SESSION_EXPIRED(
            "AUTH005",
            HttpStatus.UNAUTHORIZED,
            "Sua sessão terminou. Entre novamente."
    );

    private final String code;
    private final HttpStatus status;
    private final String message;

    Failures(String code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }

    public String getCodigo() {
        return code;
    }

    public String getMensagem() {
        return message;
    }
}
