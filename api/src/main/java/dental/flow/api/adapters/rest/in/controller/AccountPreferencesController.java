package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.request.AccountPreferencesRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.application.service.AccountPreferencesService;
import dental.flow.api.boot.security.DentalFlowUserPrincipal;
import dental.flow.api.domain.user.AccountPreferences;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth/preferences")
@Tag(name = "Autenticação")
@SecurityRequirement(name = "bearerAuth")
public class AccountPreferencesController {
    private final AccountPreferencesService service;

    public AccountPreferencesController(AccountPreferencesService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Consultar as preferências da própria conta")
    public ResponseEntity<ApiResponse<AccountPreferences>> get(@AuthenticationPrincipal DentalFlowUserPrincipal user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok("Preferências da conta.", service.find(user.userId())));
    }

    @PutMapping
    @Operation(summary = "Atualizar as preferências da própria conta")
    public ResponseEntity<ApiResponse<AccountPreferences>> update(
            @AuthenticationPrincipal DentalFlowUserPrincipal user,
            @Valid @RequestBody AccountPreferencesRequestDTO body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok("Preferências atualizadas.", service.update(user.userId(), body.toDomain())));
    }
}
