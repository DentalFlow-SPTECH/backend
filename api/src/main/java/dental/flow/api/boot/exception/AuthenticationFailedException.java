package dental.flow.api.boot.exception;

/** Falha de autenticação com resposta padronizada (401 ou 429). */
public class AuthenticationFailedException extends ApiException {
    private final long retryAfterSeconds;

    public AuthenticationFailedException(Failures failure) {
        this(failure, 0);
    }

    public AuthenticationFailedException(Failures failure, long retryAfterSeconds) {
        super(failure);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
