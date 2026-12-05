package dental.flow.api.adapters.rest.in.controller.dto.response;

import dental.flow.api.boot.security.AuthService;

import java.time.Instant;

/** Resposta de login/renovação: token de acesso para o cabeçalho Authorization e o usuário. */
public record SessionResponseDTO(
        String accessToken,
        String tokenType,
        Instant expiresAt,
        AuthenticatedUserResponseDTO user
) {
    public static SessionResponseDTO from(AuthService.Session session) {
        return new SessionResponseDTO(session.accessToken().value(), "Bearer", session.accessToken().expiresAt(),
                AuthenticatedUserResponseDTO.from(session.user()));
    }
}
