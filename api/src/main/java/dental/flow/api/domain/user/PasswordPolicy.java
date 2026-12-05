package dental.flow.api.domain.user;

import dental.flow.api.boot.exception.DomainException;
import dental.flow.api.boot.exception.Failures;

import java.util.Locale;

/**
 * Regra de senha nova: 8 a 72 caracteres (limite do BCrypt), com letra e número, diferente do login.
 * Vale no cadastro de usuário e na troca de senha; senhas já gravadas não são revalidadas.
 */
public final class PasswordPolicy {
    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 72;

    private PasswordPolicy() {
    }

    public static void validate(String password, String login) {
        if (password == null || password.isBlank()) {
            throw new DomainException(Failures.DOMAIN_ERROR, "A senha é obrigatória.");
        }
        if (password.length() < MIN_LENGTH) {
            throw new DomainException(Failures.DOMAIN_ERROR, "A senha deve ter pelo menos 8 caracteres.");
        }
        if (password.length() > MAX_LENGTH) {
            throw new DomainException(Failures.DOMAIN_ERROR, "A senha deve ter no máximo 72 caracteres.");
        }
        if (password.chars().noneMatch(Character::isLetter) || password.chars().noneMatch(Character::isDigit)) {
            throw new DomainException(Failures.DOMAIN_ERROR, "A senha deve ter letras e números.");
        }
        if (login != null && password.trim().toLowerCase(Locale.ROOT).equals(login.trim().toLowerCase(Locale.ROOT))) {
            throw new DomainException(Failures.DOMAIN_ERROR, "A senha não pode ser igual ao login.");
        }
    }
}
