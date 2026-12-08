package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.repository.RefreshTokenJpaRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import java.time.Clock;

@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService, DatabaseUserDetailsService users,
                                            RefreshTokenJpaRepository sessions, Clock clock)
            throws Exception {
        return http
                // Sem sessão nem cookie de autenticação nas rotas de dados: o token vai no cabeçalho, então não há CSRF.
                // O cookie de renovação é SameSite=Strict e as rotas que o leem exigem X-Requested-With (AuthController).
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/auth/login", "/auth/refresh", "/auth/logout").permitAll()
                        .requestMatchers("/auth/me", "/auth/password", "/auth/preferences").authenticated()
                        .requestMatchers("/user/**", "/user").hasRole("DENTISTA")
                        .requestMatchers("/dashboard/**").hasRole("DENTISTA")
                        .requestMatchers("/daily-map/**", "/inventory/**").hasRole("DENTISTA")
                        .requestMatchers(HttpMethod.POST, "/clinic", "/dentist", "/procedure").hasRole("DENTISTA")
                        .requestMatchers(HttpMethod.PUT, "/clinic/**", "/dentist/**", "/procedure/**").hasRole("DENTISTA")
                        .requestMatchers("/patient/**", "/appointment/**").hasAnyRole("DENTISTA", "RECEPCIONISTA")
                        .requestMatchers(HttpMethod.GET, "/clinic/**", "/dentist/**", "/procedure/**")
                        .hasAnyRole("DENTISTA", "RECEPCIONISTA")
                        .anyRequest().authenticated()
                )
                .addFilterBefore(new JwtAuthenticationFilter(jwtService, users, sessions, clock), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json");
                            response.getWriter().write("{\"code\":\"AUTH001\",\"status\":401,\"message\":\"Autenticação obrigatória.\"}");
                        })
                        .accessDeniedHandler((request, response, exception) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json");
                            response.getWriter().write("{\"code\":\"AUTH002\",\"status\":403,\"message\":\"Acesso não permitido para este perfil.\"}");
                        })
                )
                .build();
    }
}
