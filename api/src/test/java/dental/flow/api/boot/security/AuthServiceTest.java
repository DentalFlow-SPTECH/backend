package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.entity.RefreshTokenEntity;
import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import dental.flow.api.adapters.rest.out.persistence.repository.RefreshTokenJpaRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.boot.exception.AuthenticationFailedException;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.DomainException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneId.of("America/Sao_Paulo"));
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final SecurityProperties properties = new SecurityProperties("segredo-de-teste-com-pelo-menos-32-bytes",
            Duration.ofMinutes(15), Duration.ofHours(8), true, 5, 20, Duration.ofMinutes(15));

    private DatabaseUserDetailsService users;
    private UserJpaRepository userRepository;
    private RefreshTokenJpaRepository refreshTokens;
    private SecurityAuditService audit;
    private LoginAttemptService attempts;
    private AuthService service;
    private DentalFlowUserPrincipal ana;

    @BeforeEach
    void setUp() {
        users = mock(DatabaseUserDetailsService.class);
        userRepository = mock(UserJpaRepository.class);
        refreshTokens = mock(RefreshTokenJpaRepository.class);
        audit = mock(SecurityAuditService.class);
        attempts = new LoginAttemptService(properties, CLOCK);
        service = new AuthService(users, userRepository, refreshTokens, encoder, new JwtService(properties, CLOCK),
                attempts, audit, properties, CLOCK);
        ana = new DentalFlowUserPrincipal(1L, 10L, 20L, "Dra. Ana", "ana", encoder.encode("senha123"), "DENTISTA", true);
        when(users.findByLogin("ana")).thenReturn(Optional.of(ana));
    }

    @Test
    void shouldOpenSessionWithAccessTokenAndHashedRefreshToken() {
        AuthService.Session session = service.login("ana", "senha123", "10.0.0.1");

        assertEquals(ana, session.user());
        assertNotNull(session.accessToken().value());
        ArgumentCaptor<RefreshTokenEntity> saved = ArgumentCaptor.forClass(RefreshTokenEntity.class);
        verify(refreshTokens).save(saved.capture());
        assertEquals(AuthService.hash(session.refreshToken()), saved.getValue().getTokenHash());
        assertNotEquals(session.refreshToken(), saved.getValue().getTokenHash());
        assertEquals(LocalDateTime.now(CLOCK).plusHours(8), saved.getValue().getExpiresAt());
        verify(audit).record(SecurityAuditService.LOGIN, 1L, 1L, "10.0.0.1");
    }

    @Test
    void shouldRejectWrongPasswordUnknownUserAndDisabledUserWithSameError() {
        when(users.findByLogin("ninguem")).thenReturn(Optional.empty());
        DentalFlowUserPrincipal disabled = new DentalFlowUserPrincipal(2L, 10L, null, "Ex", "ex", encoder.encode("senha123"), "RECEPCIONISTA", false);
        when(users.findByLogin("ex")).thenReturn(Optional.of(disabled));

        AuthenticationFailedException wrong = assertThrows(AuthenticationFailedException.class, () -> service.login("ana", "errada1", "ip"));
        AuthenticationFailedException unknown = assertThrows(AuthenticationFailedException.class, () -> service.login("ninguem", "senha123", "ip"));
        AuthenticationFailedException off = assertThrows(AuthenticationFailedException.class, () -> service.login("ex", "senha123", "ip"));
        assertThrows(AuthenticationFailedException.class, () -> service.login("ana", null, "ip"));

        assertEquals("AUTH003", wrong.getCode());
        assertEquals(wrong.getMessage(), unknown.getMessage());
        assertEquals(wrong.getMessage(), off.getMessage());
        verify(audit).record(SecurityAuditService.LOGIN_FAILED, 2L, 2L, "ip");
        verify(refreshTokens, never()).save(any());
    }

    @Test
    void shouldLockAfterFiveFailures() {
        for (int i = 0; i < 5; i++) {
            assertThrows(AuthenticationFailedException.class, () -> service.login("ana", "errada1", "ip"));
        }
        AuthenticationFailedException locked = assertThrows(AuthenticationFailedException.class, () -> service.login("ana", "senha123", "ip"));
        assertEquals("AUTH004", locked.getCode());
        assertEquals(429, locked.getStatus().value());
        assertEquals(900, locked.getRetryAfterSeconds());
        verify(audit).record(SecurityAuditService.LOGIN_LOCKED, 1L, 1L, "ip");
    }

    @Test
    void shouldRotateRefreshToken() {
        RefreshTokenEntity stored = new RefreshTokenEntity(1L, AuthService.hash("antigo"), LocalDateTime.now(CLOCK), LocalDateTime.now(CLOCK).plusHours(1));
        when(refreshTokens.findByTokenHash(AuthService.hash("antigo"))).thenReturn(Optional.of(stored));
        when(users.findById(1L)).thenReturn(Optional.of(ana));

        AuthService.Session session = service.refresh("antigo");

        assertEquals(LocalDateTime.now(CLOCK), stored.getRevokedAt());
        assertNotEquals("antigo", session.refreshToken());
        verify(refreshTokens).save(any(RefreshTokenEntity.class));
    }

    @Test
    void shouldRevokeEverythingWhenRevokedTokenIsReused() {
        RefreshTokenEntity stored = new RefreshTokenEntity(1L, AuthService.hash("usado"), LocalDateTime.now(CLOCK), LocalDateTime.now(CLOCK).plusHours(1));
        stored.setRevokedAt(LocalDateTime.now(CLOCK).minusMinutes(1));
        when(refreshTokens.findByTokenHash(AuthService.hash("usado"))).thenReturn(Optional.of(stored));

        AuthenticationFailedException failure = assertThrows(AuthenticationFailedException.class, () -> service.refresh("usado"));

        assertEquals("AUTH005", failure.getCode());
        verify(refreshTokens).revokeAllForUser(1L, LocalDateTime.now(CLOCK));
        verify(audit).record(SecurityAuditService.TOKEN_REUSE, 1L, 1L, null);
    }

    @Test
    void shouldRejectMissingExpiredOrDisabledRefresh() {
        assertThrows(AuthenticationFailedException.class, () -> service.refresh(null));
        assertThrows(AuthenticationFailedException.class, () -> service.refresh(" "));
        assertThrows(AuthenticationFailedException.class, () -> service.refresh("x".repeat(101)));
        assertThrows(AuthenticationFailedException.class, () -> service.refresh("desconhecido"));

        RefreshTokenEntity expired = new RefreshTokenEntity(1L, AuthService.hash("velho"), LocalDateTime.now(CLOCK).minusHours(9), LocalDateTime.now(CLOCK).minusHours(1));
        when(refreshTokens.findByTokenHash(AuthService.hash("velho"))).thenReturn(Optional.of(expired));
        assertThrows(AuthenticationFailedException.class, () -> service.refresh("velho"));

        RefreshTokenEntity valid = new RefreshTokenEntity(2L, AuthService.hash("ok"), LocalDateTime.now(CLOCK), LocalDateTime.now(CLOCK).plusHours(1));
        when(refreshTokens.findByTokenHash(AuthService.hash("ok"))).thenReturn(Optional.of(valid));
        when(users.findById(2L)).thenReturn(Optional.of(new DentalFlowUserPrincipal(2L, 10L, null, "Ex", "ex", "x", "RECEPCIONISTA", false)));
        assertThrows(AuthenticationFailedException.class, () -> service.refresh("ok"));
    }

    @Test
    void shouldRevokeOnLogoutOnlyOnce() {
        RefreshTokenEntity stored = new RefreshTokenEntity(1L, AuthService.hash("atual"), LocalDateTime.now(CLOCK), LocalDateTime.now(CLOCK).plusHours(1));
        when(refreshTokens.findByTokenHash(AuthService.hash("atual"))).thenReturn(Optional.of(stored));

        service.logout("atual");
        service.logout("atual");
        service.logout(null);

        assertNotNull(stored.getRevokedAt());
        verify(audit, times(1)).record(SecurityAuditService.LOGOUT, 1L, 1L, null);
    }

    @Test
    void shouldChangePasswordAndCloseOtherSessions() {
        UserEntity entity = new UserEntity("Dra. Ana", "ana", encoder.encode("senha123"), 10L, 20L, "DENTISTA", true);
        entity.setId(1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(entity));

        AuthService.Session session = service.changePassword(ana, "senha123", "novaSenha9");

        assertTrue(encoder.matches("novaSenha9", entity.getPassword()));
        verify(refreshTokens).revokeAllForUser(1L, LocalDateTime.now(CLOCK));
        verify(audit).record(SecurityAuditService.PASSWORD_CHANGED, 1L, 1L, null);
        assertNotNull(session.refreshToken());
    }

    @Test
    void shouldRejectInvalidPasswordChanges() {
        UserEntity entity = new UserEntity("Dra. Ana", "ana", encoder.encode("senha123"), 10L, 20L, "DENTISTA", true);
        entity.setId(1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(entity));

        assertThrows(BusinessException.class, () -> service.changePassword(ana, "errada", "novaSenha9"));
        assertThrows(BusinessException.class, () -> service.changePassword(ana, null, "novaSenha9"));
        assertThrows(DomainException.class, () -> service.changePassword(ana, "senha123", "curta1"));
        assertThrows(BusinessException.class, () -> service.changePassword(ana, "senha123", "senha123"));
        when(userRepository.findById(9L)).thenReturn(Optional.empty());
        DentalFlowUserPrincipal ghost = new DentalFlowUserPrincipal(9L, 10L, null, "X", "x", "x", "RECEPCIONISTA", true);
        assertThrows(AuthenticationFailedException.class, () -> service.changePassword(ghost, "a", "b"));
    }
}
