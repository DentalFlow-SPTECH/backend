package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.request.ChangePasswordRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.request.LoginRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.adapters.rest.in.controller.dto.response.AuthenticatedUserResponseDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.SessionResponseDTO;
import dental.flow.api.boot.exception.AuthenticationFailedException;
import dental.flow.api.boot.exception.ErrorResponse;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.security.AuthService;
import dental.flow.api.boot.security.DentalFlowUserPrincipal;
import dental.flow.api.boot.security.SecurityProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * Sessão: POST /auth/login devolve o token de acesso (vai no cabeçalho Authorization) e grava o token de renovação
 * num cookie HttpOnly, Secure e SameSite=Strict, restrito a /auth. As rotas que leem o cookie exigem o cabeçalho
 * X-Requested-With, que um formulário de outro site não consegue enviar.
 */
@RestController
@RequestMapping("/auth")
@Tag(name = "Autenticação", description = "Entrada, renovação e encerramento da sessão com JWT")
public class AuthController {
    static final String REFRESH_COOKIE = "df_refresh";
    private static final String AJAX_HEADER = "X-Requested-With";

    private final AuthService authService;
    private final SecurityProperties properties;

    public AuthController(AuthService authService, SecurityProperties properties) {
        this.authService = authService;
        this.properties = properties;
    }

    @PostMapping("/login")
    @Operation(summary = "Entrar com login e senha")
    public ResponseEntity<ApiResponse<SessionResponseDTO>> login(@RequestBody LoginRequestDTO body, HttpServletRequest request) {
        AuthService.Session session = authService.login(body.login(), body.password(), request.getRemoteAddr());
        return withSession("Sessão iniciada.", session, request);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Renovar o token de acesso com o cookie de renovação")
    public ResponseEntity<?> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            @RequestHeader(name = AJAX_HEADER, required = false) String ajax,
            HttpServletRequest request) {
        requireAjax(ajax);
        try {
            return withSession("Sessão renovada.", authService.refresh(refreshToken), request);
        } catch (AuthenticationFailedException exception) {
            return ResponseEntity.status(exception.getStatus())
                    .header(HttpHeaders.SET_COOKIE, clearCookie(request).toString())
                    .body(new ErrorResponse(exception.getCode(), exception.getStatus().value(), exception.getMessage(), null));
        }
    }

    @PostMapping("/logout")
    @Operation(summary = "Encerrar a sessão")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            @RequestHeader(name = AJAX_HEADER, required = false) String ajax,
            HttpServletRequest request) {
        requireAjax(ajax);
        authService.logout(refreshToken);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearCookie(request).toString()).build();
    }

    @GetMapping("/me")
    @Operation(summary = "Consultar o usuário autenticado")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<ApiResponse<AuthenticatedUserResponseDTO>> me(@AuthenticationPrincipal DentalFlowUserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok("Usuário autenticado com sucesso.", AuthenticatedUserResponseDTO.from(principal)));
    }

    @PutMapping("/password")
    @Operation(summary = "Trocar a própria senha; encerra as outras sessões")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<ApiResponse<SessionResponseDTO>> changePassword(
            @AuthenticationPrincipal DentalFlowUserPrincipal principal,
            @RequestBody ChangePasswordRequestDTO body,
            HttpServletRequest request) {
        AuthService.Session session = authService.changePassword(principal, body.currentPassword(), body.newPassword());
        return withSession("Senha alterada.", session, request);
    }

    private ResponseEntity<ApiResponse<SessionResponseDTO>> withSession(String message, AuthService.Session session,
                                                                         HttpServletRequest request) {
        ResponseCookie cookie = baseCookie(request, session.refreshToken()).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.ok(message, SessionResponseDTO.from(session)));
    }

    // Sem Max-Age: o cookie some quando o navegador fecha; a validade real (8 h) é conferida no servidor.
    private ResponseCookie.ResponseCookieBuilder baseCookie(HttpServletRequest request, String value) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(properties.cookieSecure() || request.isSecure())
                .sameSite("Strict")
                .path(request.getContextPath() + "/auth");
    }

    private ResponseCookie clearCookie(HttpServletRequest request) {
        return baseCookie(request, "").maxAge(0).build();
    }

    private static void requireAjax(String ajax) {
        if (!"XMLHttpRequest".equals(ajax)) {
            throw new AuthenticationFailedException(Failures.UNAUTHORIZED);
        }
    }
}
