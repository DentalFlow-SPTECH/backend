package dental.flow.api.boot.security;

import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limita tentativas de entrada erradas por login e por IP, dentro de uma janela igual ao tempo de bloqueio.
 * Fica em memória: vale para uma instância da API, como na infra atual, e zera quando ela reinicia.
 */
@Service
public class LoginAttemptService {
    private static final int MAX_TRACKED = 10_000;

    private final SecurityProperties properties;
    private final Clock clock;
    private final Map<String, Window> byLogin = new ConcurrentHashMap<>();
    private final Map<String, Window> byIp = new ConcurrentHashMap<>();

    public LoginAttemptService(SecurityProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** Segundos até poder tentar de novo; 0 quando a tentativa é permitida. */
    public long secondsLocked(String login, String ip) {
        Instant now = clock.instant();
        return Math.max(lockedFor(byLogin.get(key(login)), properties.maxLoginFailures(), now),
                ip == null ? 0 : lockedFor(byIp.get(ip), properties.maxIpFailures(), now));
    }

    public void recordFailure(String login, String ip) {
        Instant now = clock.instant();
        if (byLogin.size() > MAX_TRACKED || byIp.size() > MAX_TRACKED) {
            purge(now);
        }
        byLogin.merge(key(login), new Window(1, now), (old, ignored) -> old.next(now, properties.lockDuration()));
        if (ip != null) {
            byIp.merge(ip, new Window(1, now), (old, ignored) -> old.next(now, properties.lockDuration()));
        }
    }

    public void recordSuccess(String login) {
        byLogin.remove(key(login));
    }

    private long lockedFor(Window window, int max, Instant now) {
        if (window == null || window.failures() < max) {
            return 0;
        }
        Instant until = window.lastFailure().plus(properties.lockDuration());
        return now.isBefore(until) ? Math.max(1, Duration.between(now, until).toSeconds()) : 0;
    }

    private void purge(Instant now) {
        Instant limit = now.minus(properties.lockDuration());
        byLogin.values().removeIf(window -> window.lastFailure().isBefore(limit));
        byIp.values().removeIf(window -> window.lastFailure().isBefore(limit));
    }

    private static String key(String login) {
        return login == null ? "" : login.trim().toLowerCase(Locale.ROOT);
    }

    record Window(int failures, Instant lastFailure) {
        Window next(Instant now, Duration window) {
            boolean expired = !now.isBefore(lastFailure.plus(window));
            return new Window(expired ? 1 : failures + 1, now);
        }
    }
}
