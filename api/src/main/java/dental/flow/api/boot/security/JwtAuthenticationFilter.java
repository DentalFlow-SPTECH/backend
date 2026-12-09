package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.repository.RefreshTokenJpaRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Lê "Authorization: Bearer <token>", valida o JWT e carrega o usuário do banco a cada requisição, para que um
 * usuário desativado perca o acesso na hora. Sem token válido, a requisição segue anônima e as regras do
 * SecurityConfig respondem 401.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final String PREFIX = "Bearer ";
    private final JwtService jwtService;
    private final DatabaseUserDetailsService users;
    private final RefreshTokenJpaRepository sessions;
    private final Clock clock;

    public JwtAuthenticationFilter(JwtService jwtService, DatabaseUserDetailsService users, RefreshTokenJpaRepository sessions, Clock clock) {
        this.jwtService = jwtService;
        this.users = users;
        this.sessions = sessions;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(PREFIX) && SecurityContextHolder.getContext().getAuthentication() == null) {
            var authenticated = jwtService.identityFrom(header.substring(PREFIX.length()).trim())
                    .flatMap(identity -> users.findByLogin(identity.login())
                            .filter(DentalFlowUserPrincipal::isEnabled)
                            .filter(user -> sessions.existsByTokenHashAndUserIdAndRevokedAtIsNullAndExpiresAtAfter(
                                    identity.sessionRef(), user.userId(), LocalDateTime.now(clock))));
            String selectedClinic = request.getHeader("X-Clinic-Id");
            if (authenticated.isPresent() && selectedClinic != null) {
                authenticated = selectedClinic(authenticated.get(), selectedClinic);
                if (authenticated.isEmpty()) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"code\":\"AUTH002\",\"status\":403,\"message\":\"Acesso a esta clínica não permitido.\"}");
                    return;
                }
            }
            authenticated.ifPresent(user -> {
                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
                        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    });
        }
        chain.doFilter(request, response);
    }

    private static Optional<DentalFlowUserPrincipal> selectedClinic(DentalFlowUserPrincipal user, String selected) {
        try {
            return user.forClinic(Long.valueOf(selected));
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
    }
}
