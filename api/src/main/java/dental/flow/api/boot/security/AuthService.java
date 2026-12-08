package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.entity.RefreshTokenEntity;
import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import dental.flow.api.adapters.rest.out.persistence.repository.RefreshTokenJpaRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.boot.exception.AuthenticationFailedException;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.domain.user.PasswordPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Sessão com JWT: token de acesso curto (JwtService) e token de renovação opaco, guardado só como hash e trocado a
 * cada uso. Reapresentar um token já trocado indica roubo: todas as sessões do usuário são encerradas.
 */
@Service
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DatabaseUserDetailsService users;
    private final UserJpaRepository userRepository;
    private final RefreshTokenJpaRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService attempts;
    private final SecurityAuditService audit;
    private final SecurityProperties properties;
    private final Clock clock;
    // Hash de um valor aleatório: compara a senha mesmo para login inexistente, para o tempo de resposta não revelar quem existe.
    private final String dummyHash;

    public AuthService(DatabaseUserDetailsService users, UserJpaRepository userRepository, RefreshTokenJpaRepository refreshTokens,
                       PasswordEncoder passwordEncoder, JwtService jwtService, LoginAttemptService attempts,
                       SecurityAuditService audit, SecurityProperties properties, Clock clock) {
        this.users = users;
        this.userRepository = userRepository;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.attempts = attempts;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(Long.toHexString(RANDOM.nextLong()));
    }

    @Transactional(noRollbackFor = AuthenticationFailedException.class)
    public Session login(String login, String password, String ip) {
        long locked = attempts.secondsLocked(login, ip);
        if (locked > 0) {
            users.findByLogin(login).ifPresent(user -> audit.record(SecurityAuditService.LOGIN_LOCKED, user.userId(), user.userId(), ip));
            throw new AuthenticationFailedException(Failures.TOO_MANY_ATTEMPTS, locked);
        }
        Optional<DentalFlowUserPrincipal> found = users.findByLogin(login);
        String hash = found.map(DentalFlowUserPrincipal::getPassword).orElse(dummyHash);
        boolean matches = password != null && passwordEncoder.matches(password, hash);
        if (found.isEmpty() || !matches || !found.get().isEnabled()) {
            attempts.recordFailure(login, ip);
            found.ifPresent(user -> audit.record(SecurityAuditService.LOGIN_FAILED, user.userId(), user.userId(), ip));
            throw new AuthenticationFailedException(Failures.INVALID_CREDENTIALS);
        }
        DentalFlowUserPrincipal user = found.get();
        attempts.recordSuccess(login);
        refreshTokens.deleteExpiredBefore(LocalDateTime.now(clock).minusDays(1));
        audit.record(SecurityAuditService.LOGIN, user.userId(), user.userId(), ip);
        return open(user);
    }

    @Transactional(noRollbackFor = AuthenticationFailedException.class)
    public Session refresh(String rawToken) {
        RefreshTokenEntity current = findToken(rawToken).orElseThrow(AuthService::expired);
        LocalDateTime now = LocalDateTime.now(clock);
        if (current.getRevokedAt() != null) {
            if (current.isRotated()) {
                refreshTokens.revokeAllForUser(current.getUserId(), now);
                audit.record(SecurityAuditService.TOKEN_REUSE, current.getUserId(), current.getUserId(), null);
            }
            throw expired();
        }
        if (!current.getExpiresAt().isAfter(now)) {
            throw expired();
        }
        current.markRotated(now);
        DentalFlowUserPrincipal user = users.findById(current.getUserId())
                .filter(DentalFlowUserPrincipal::isEnabled)
                .orElseThrow(AuthService::expired);
        return open(user);
    }

    @Transactional
    public void logout(String rawToken) {
        findToken(rawToken).ifPresent(token -> {
            if (token.getRevokedAt() == null) {
                token.setRevokedAt(LocalDateTime.now(clock));
                audit.record(SecurityAuditService.LOGOUT, token.getUserId(), token.getUserId(), null);
            }
        });
    }

    @Transactional
    public Session changePassword(DentalFlowUserPrincipal principal, String currentPassword, String newPassword) {
        UserEntity user = userRepository.findById(principal.userId()).orElseThrow(AuthService::expired);
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "A senha atual não confere.");
        }
        PasswordPolicy.validate(newPassword, user.getLogin());
        if (passwordEncoder.matches(newPassword, user.getPassword())) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "A nova senha deve ser diferente da atual.");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        revokeAll(user.getId());
        audit.record(SecurityAuditService.PASSWORD_CHANGED, user.getId(), user.getId(), null);
        return open(DatabaseUserDetailsService.toPrincipal(user));
    }

    /** Encerra todas as sessões do usuário (troca de senha, desativação). */
    @Transactional
    public void revokeAll(Long userId) {
        refreshTokens.revokeAllForUser(userId, LocalDateTime.now(clock));
    }

    private Session open(DentalFlowUserPrincipal user) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime now = LocalDateTime.now(clock);
        String sessionRef = hash(raw);
        refreshTokens.save(new RefreshTokenEntity(user.userId(), sessionRef, now, now.plus(properties.refreshTokenTtl())));
        return new Session(user, jwtService.issue(user, sessionRef), raw);
    }

    private Optional<RefreshTokenEntity> findToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 100) {
            return Optional.empty();
        }
        return refreshTokens.findByTokenHash(hash(rawToken));
    }

    static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static AuthenticationFailedException expired() {
        return new AuthenticationFailedException(Failures.SESSION_EXPIRED);
    }

    public record Session(DentalFlowUserPrincipal user, JwtService.IssuedToken accessToken, String refreshToken) {
    }
}
