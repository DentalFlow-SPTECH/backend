package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.entity.AuditEntity;
import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import dental.flow.api.adapters.rest.out.persistence.repository.AuditJpaRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.DomainException;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.domain.user.PasswordPolicy;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SecurityComponentsTest {
    private static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");
    private static final String SECRET = "segredo-de-teste-com-pelo-menos-32-bytes";
    private final DentalFlowUserPrincipal ana = new DentalFlowUserPrincipal(1L, 10L, 20L, "Dra. Ana", "ana", "hash", "DENTISTA", true);

    private static SecurityProperties properties(String secret) {
        return new SecurityProperties(secret, Duration.ofMinutes(15), Duration.ofHours(8), true, 3, 5, Duration.ofMinutes(15));
    }

    @Test
    void jwtShouldRoundTripAndExpire() {
        JwtService issuer = new JwtService(properties(SECRET), Clock.fixed(NOW, ZoneId.of("UTC")));
        JwtService.IssuedToken token = issuer.issue(ana, "sessao-de-teste");

        assertEquals(NOW.plus(Duration.ofMinutes(15)), token.expiresAt());
        assertEquals(Optional.of(new JwtService.AccessIdentity("ana", "sessao-de-teste")), issuer.identityFrom(token.value()));

        JwtService later = new JwtService(properties(SECRET), Clock.fixed(NOW.plus(Duration.ofMinutes(16)), ZoneId.of("UTC")));
        assertTrue(later.identityFrom(token.value()).isEmpty());
    }

    @Test
    void jwtShouldRejectForeignTamperedAndGarbageTokens() {
        Clock clock = Clock.systemUTC();
        JwtService mine = new JwtService(properties(SECRET), clock);
        JwtService other = new JwtService(properties("outro-segredo-diferente-com-32-bytes!!"), clock);
        String token = mine.issue(ana, "sessao-de-teste").value();

        assertTrue(other.identityFrom(token).isEmpty());
        assertTrue(mine.identityFrom(token.substring(0, token.length() - 2) + "xx").isEmpty());
        assertTrue(mine.identityFrom("lixo").isEmpty());
        assertTrue(mine.identityFrom("").isEmpty());
    }

    @Test
    void jwtShouldRequireLongSecretOrGenerateOne() {
        assertThrows(IllegalStateException.class, () -> new JwtService(properties("curto"), Clock.systemUTC()));
        JwtService random = new JwtService(properties(""), Clock.systemUTC());
        assertEquals("ana", random.identityFrom(random.issue(ana, "sessao-aleatoria").value()).orElseThrow().login());
        assertNotNull(new JwtService(properties(null), Clock.systemUTC()).issue(ana, "sessao-de-teste").value());
    }

    @Test
    void securityPropertiesShouldApplyDefaults() {
        SecurityProperties defaults = new SecurityProperties(null, null, null, false, 0, 0, null);
        assertEquals(Duration.ofMinutes(15), defaults.accessTokenTtl());
        assertEquals(Duration.ofHours(8), defaults.refreshTokenTtl());
        assertEquals(5, defaults.maxLoginFailures());
        assertEquals(5, defaults.maxIpFailures());
        assertEquals(Duration.ofMinutes(15), defaults.lockDuration());
    }

    @Test
    void loginAttemptsShouldLockByLoginAndByIpAndReleaseAfterWindow() {
        MutableClock clock = new MutableClock(NOW);
        LoginAttemptService attempts = new LoginAttemptService(properties(SECRET), clock);

        attempts.recordFailure(" ANA ", "1.1.1.1");
        attempts.recordFailure("ana", "1.1.1.1");
        assertEquals(0, attempts.secondsLocked("ana", "2.2.2.2"));
        attempts.recordFailure("ana", null);
        assertEquals(900, attempts.secondsLocked("ana", "2.2.2.2"));

        for (int i = 0; i < 5; i++) {
            attempts.recordFailure("usuario" + i, "3.3.3.3");
        }
        assertTrue(attempts.secondsLocked("outro", "3.3.3.3") > 0);

        clock.now = NOW.plus(Duration.ofMinutes(15));
        assertEquals(0, attempts.secondsLocked("ana", "3.3.3.3"));
        attempts.recordFailure("ana", "4.4.4.4");
        assertEquals(0, attempts.secondsLocked("ana", "4.4.4.4"));

        attempts.recordSuccess("ana");
        assertEquals(0, attempts.secondsLocked(null, null));
    }

    @Test
    void passwordPolicyShouldEnforceRules() {
        assertDoesNotThrow(() -> PasswordPolicy.validate("senha123", "ana"));
        assertThrows(DomainException.class, () -> PasswordPolicy.validate(null, "ana"));
        assertThrows(DomainException.class, () -> PasswordPolicy.validate("  ", "ana"));
        assertThrows(DomainException.class, () -> PasswordPolicy.validate("abc12", "ana"));
        assertThrows(DomainException.class, () -> PasswordPolicy.validate("a1".repeat(37), "ana"));
        assertThrows(DomainException.class, () -> PasswordPolicy.validate("somenteletras", "ana"));
        assertThrows(DomainException.class, () -> PasswordPolicy.validate("12345678", "ana"));
        assertThrows(DomainException.class, () -> PasswordPolicy.validate("Carla2026", "carla2026"));
        assertDoesNotThrow(() -> PasswordPolicy.validate("senha123", null));
    }

    @Test
    void auditShouldSaveEventAndSwallowFailures() {
        AuditJpaRepository repository = mock(AuditJpaRepository.class);
        SecurityAuditService audit = new SecurityAuditService(repository, Clock.fixed(NOW, ZoneId.of("UTC")));
        audit.record(SecurityAuditService.LOGIN, 1L, 1L, "ip");
        verify(repository).save(any(AuditEntity.class));

        when(repository.save(any())).thenThrow(new IllegalStateException("banco fora"));
        assertDoesNotThrow(() -> audit.record(SecurityAuditService.LOGOUT, 1L, 1L, null));
    }

    @Test
    void userAccessShouldListToggleAndProtectOwnAccount() {
        UserJpaRepository repository = mock(UserJpaRepository.class);
        AuthService authService = mock(AuthService.class);
        SecurityAuditService audit = mock(SecurityAuditService.class);
        UserAccessService service = new UserAccessService(repository, authService, audit,
                mock(dental.flow.api.adapters.rest.out.persistence.repository.DentistJpaRepository.class));
        UserEntity carla = new UserEntity("Carla", "carla", "hash", 10L, "RECEPCIONISTA", true);
        carla.setId(2L);
        UserEntity self = new UserEntity("Dra. Ana", "ana", "hash", 10L, 20L, "DENTISTA", true);
        self.setId(1L);
        UserEntity foreign = new UserEntity("Outro", "outro", "hash", 99L, "RECEPCIONISTA", true);
        foreign.setId(3L);
        when(repository.findByClinic_IdOrderByNameAsc(10L)).thenReturn(List.of(carla, self));
        when(repository.findById(2L)).thenReturn(Optional.of(carla));
        when(repository.findById(1L)).thenReturn(Optional.of(self));
        when(repository.findById(3L)).thenReturn(Optional.of(foreign));

        assertEquals(2, service.list(10L).size());
        assertFalse(service.setActive(ana, 2L, false).getActive());
        verify(authService).revokeAll(2L);
        verify(audit).record(SecurityAuditService.USER_DISABLED, 2L, 1L, null);
        assertFalse(service.setActive(ana, 2L, false).getActive());
        verify(repository, times(1)).save(carla);
        assertTrue(service.setActive(ana, 2L, true).getActive());
        verify(audit).record(SecurityAuditService.USER_ENABLED, 2L, 1L, null);

        assertThrows(BusinessException.class, () -> service.setActive(ana, 1L, false));
        assertThrows(NotFoundException.class, () -> service.setActive(ana, 3L, false));
        assertThrows(NotFoundException.class, () -> service.setActive(ana, 4L, false));
    }

    @Test
    void userDetailsShouldFindByLoginAndId() {
        UserJpaRepository repository = mock(UserJpaRepository.class);
        DatabaseUserDetailsService service = new DatabaseUserDetailsService(repository);
        UserEntity carla = new UserEntity("Carla", "carla", "hash", 10L, "RECEPCIONISTA", false);
        carla.setId(2L);
        when(repository.findByLogin("carla")).thenReturn(Optional.of(carla));
        when(repository.findById(2L)).thenReturn(Optional.of(carla));

        assertFalse(service.findByLogin(" CARLA ").orElseThrow().isEnabled());
        assertTrue(service.findByLogin(null).isEmpty());
        assertEquals("carla", service.findById(2L).orElseThrow().getUsername());
        assertTrue(service.findById(null).isEmpty());
    }

    private static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
