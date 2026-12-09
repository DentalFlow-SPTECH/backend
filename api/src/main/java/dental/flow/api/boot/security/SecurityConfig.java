package dental.flow.api.boot.security;

import static dental.flow.api.domain.user.Permission.*;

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
                        .requestMatchers("/system", "/system/**").hasRole("ADMIN")
                        .requestMatchers("/user/**", "/user").hasRole("DENTISTA")
                        .requestMatchers("/clinic/*/members", "/clinic/*/members/**").hasRole("DENTISTA")
                        .requestMatchers(HttpMethod.POST, "/clinic").hasRole("DENTISTA")
                        .requestMatchers(HttpMethod.GET, "/clinic/*").hasAuthority(CLINIC_READ.name())
                        .requestMatchers(HttpMethod.PUT, "/clinic/*").hasAuthority(CLINIC_EDIT.name())
                        .requestMatchers(HttpMethod.GET, "/dashboard", "/dashboard/**").hasAuthority(DASHBOARD_READ.name())
                        .requestMatchers(HttpMethod.GET, "/insurance-claims/eligible").hasAuthority(CLAIM_CREATE.name())
                        .requestMatchers(HttpMethod.GET, "/insurance-claims", "/insurance-claims/**").hasAuthority(CLAIM_READ.name())
                        .requestMatchers(HttpMethod.POST, "/insurance-claims").hasAuthority(CLAIM_CREATE.name())
                        .requestMatchers(HttpMethod.PUT, "/insurance-claims/*").hasAuthority(CLAIM_UPDATE.name())
                        .requestMatchers(HttpMethod.POST, "/insurance-claims/*/events").hasAuthority(CLAIM_UPDATE.name())
                        .requestMatchers(HttpMethod.GET, "/patient", "/patient/**").hasAuthority(PATIENT_READ.name())
                        .requestMatchers(HttpMethod.POST, "/patient").hasAuthority(PATIENT_CREATE.name())
                        .requestMatchers(HttpMethod.PUT, "/patient/*").hasAuthority(PATIENT_EDIT.name())
                        .requestMatchers(HttpMethod.PATCH, "/patient/*/status").hasAuthority(PATIENT_STATUS.name())
                        .requestMatchers(HttpMethod.GET, "/appointment", "/appointment/**").hasAuthority(AGENDA_READ.name())
                        .requestMatchers(HttpMethod.POST, "/appointment").hasAuthority(APPOINTMENT_CREATE.name())
                        .requestMatchers(HttpMethod.PUT, "/appointment/*").hasAuthority(APPOINTMENT_EDIT.name())
                        .requestMatchers(HttpMethod.PATCH, "/appointment/*/status")
                        .hasAnyAuthority(APPOINTMENT_STATUS.name(), APPOINTMENT_CANCEL.name(), APPOINTMENT_MISSED.name())
                        .requestMatchers(HttpMethod.GET, "/daily-map", "/daily-map/**").hasAuthority(MAP_READ.name())
                        .requestMatchers(HttpMethod.POST, "/daily-map").hasAuthority(MAP_CREATE.name())
                        .requestMatchers(HttpMethod.PUT, "/daily-map/*").hasAuthority(MAP_EDIT.name())
                        .requestMatchers(HttpMethod.PATCH, "/daily-map/*/close").hasAuthority(MAP_CLOSE.name())
                        .requestMatchers(HttpMethod.GET, "/inventory/**").hasAuthority(INVENTORY_READ.name())
                        .requestMatchers(HttpMethod.POST, "/inventory/products", "/inventory/equipment").hasAuthority(INVENTORY_CREATE.name())
                        .requestMatchers(HttpMethod.PUT, "/inventory/products/*", "/inventory/equipment/*").hasAuthority(INVENTORY_EDIT.name())
                        .requestMatchers(HttpMethod.POST, "/inventory/products/*/movements").hasAuthority(INVENTORY_MOVEMENT.name())
                        // Os mesmos catálogos alimentam os formulários e rótulos da Agenda, do Painel e do Mapa do dia.
                        .requestMatchers(HttpMethod.GET, "/dentist")
                        .hasAnyAuthority("ROLE_DENTISTA", CLINIC_READ.name(), AGENDA_READ.name(), DASHBOARD_READ.name(), MAP_READ.name())
                        .requestMatchers(HttpMethod.GET, "/dentist/*/schedule").hasAnyAuthority(AGENDA_READ.name(), DENTIST_EDIT.name())
                        .requestMatchers(HttpMethod.GET, "/dentist/*/performance").hasAuthority(DASHBOARD_READ.name())
                        .requestMatchers(HttpMethod.PUT, "/dentist/*/work-hours").hasAuthority(DENTIST_EDIT.name())
                        .requestMatchers(HttpMethod.POST, "/dentist/*/blocks").hasAuthority(DENTIST_EDIT.name())
                        .requestMatchers(HttpMethod.DELETE, "/dentist/*/blocks/*").hasAuthority(DENTIST_EDIT.name())
                        .requestMatchers(HttpMethod.GET, "/dentist/*", "/procedure", "/procedure/*")
                        .hasAnyAuthority(CLINIC_READ.name(), AGENDA_READ.name(), DASHBOARD_READ.name(), MAP_READ.name())
                        .requestMatchers(HttpMethod.POST, "/dentist").hasAuthority(DENTIST_CREATE.name())
                        .requestMatchers(HttpMethod.PUT, "/dentist/*").hasAuthority(DENTIST_EDIT.name())
                        .requestMatchers(HttpMethod.POST, "/procedure").hasAuthority(PROCEDURE_CREATE.name())
                        .requestMatchers(HttpMethod.PUT, "/procedure/*").hasAuthority(PROCEDURE_EDIT.name())
                        .requestMatchers("/clinic/**", "/dashboard/**", "/patient/**", "/appointment/**", "/daily-map/**",
                                "/inventory/**", "/dentist/**", "/procedure/**", "/insurance-claims", "/insurance-claims/**").denyAll()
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
