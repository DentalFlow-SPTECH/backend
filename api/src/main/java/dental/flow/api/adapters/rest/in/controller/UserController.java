package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.request.RegisterUserRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.request.UpdateUserPermissionsRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.request.UpdateUserRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.adapters.rest.in.controller.dto.response.RegisterUserResponseDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.UserSummaryResponseDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.UserPermissionsResponseDTO;
import dental.flow.api.adapters.rest.in.controller.mapper.UserWebMapper;
import dental.flow.api.application.in.RegisterUserUseCase;
import dental.flow.api.boot.security.ClinicAccess;
import dental.flow.api.boot.security.DentalFlowUserPrincipal;
import dental.flow.api.boot.security.UserAccessService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/user")
@Tag(name = "Usuários", description = "Cadastro de dentistas e recepcionistas no sistema")
public class UserController {

    private final RegisterUserUseCase registerUserUseCase;
    private final UserAccessService userAccessService;

    public UserController(RegisterUserUseCase registerUserUseCase, UserAccessService userAccessService) {
        this.registerUserUseCase = registerUserUseCase;
        this.userAccessService = userAccessService;
    }

    @PutMapping("/{id}")
    @Operation(summary = "Editar nome e perfil de acesso de um usuário da clínica")
    public ResponseEntity<ApiResponse<UserSummaryResponseDTO>> update(@PathVariable Long id, @RequestBody UpdateUserRequestDTO body) {
        UserSummaryResponseDTO data = UserSummaryResponseDTO.from(userAccessService.updateProfile(
                ClinicAccess.currentUser(), id, body.name(), body.accessLevel(), body.dentistId()));
        return ResponseEntity.ok(ApiResponse.ok("Perfil de acesso atualizado.", data));
    }

    @GetMapping
    @Operation(summary = "Listar os acessos da clínica")
    public ResponseEntity<ApiResponse<List<UserSummaryResponseDTO>>> list() {
        Long clinicId = ClinicAccess.requireClinic(null);
        List<UserSummaryResponseDTO> data = userAccessService.list(clinicId).stream().map(UserSummaryResponseDTO::from).toList();
        return ResponseEntity.ok(ApiResponse.ok("Usuários listados com sucesso.", data));
    }

    @GetMapping("/{id}/permissions")
    public ResponseEntity<ApiResponse<UserPermissionsResponseDTO>> permissions(@PathVariable Long id) {
        var data = UserPermissionsResponseDTO.from(userAccessService.permissions(ClinicAccess.currentUser(), id));
        return ResponseEntity.ok(ApiResponse.ok("Permissões consultadas com sucesso.", data));
    }

    @PutMapping("/{id}/permissions")
    public ResponseEntity<ApiResponse<UserPermissionsResponseDTO>> updatePermissions(@PathVariable Long id,
                                                                                      @RequestBody UpdateUserPermissionsRequestDTO body) {
        var data = UserPermissionsResponseDTO.from(userAccessService.updatePermissions(ClinicAccess.currentUser(), id, body.permissions()));
        return ResponseEntity.ok(ApiResponse.ok("Permissões atualizadas com sucesso.", data));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Ativar ou desativar um acesso; desativar encerra as sessões dele")
    public ResponseEntity<ApiResponse<UserSummaryResponseDTO>> setStatus(@PathVariable Long id, @RequestParam boolean active) {
        DentalFlowUserPrincipal actor = ClinicAccess.currentUser();
        UserSummaryResponseDTO data = UserSummaryResponseDTO.from(userAccessService.setActive(actor, id, active));
        return ResponseEntity.ok(ApiResponse.ok(active ? "Acesso ativado." : "Acesso desativado.", data));
    }

    @PostMapping
    @Operation(summary = "Cadastrar um usuário")
    public ResponseEntity<ApiResponse<RegisterUserResponseDTO>> register(@RequestBody RegisterUserRequestDTO requestDTO) {
        ClinicAccess.requireClinic(requestDTO.clinicId());
        RegisterUserResponseDTO data = registerUserUseCase.register(UserWebMapper.toCommand(requestDTO));
        userAccessService.recordRegistration(ClinicAccess.currentUser(), requestDTO.login());
        ApiResponse<RegisterUserResponseDTO> response = ApiResponse.created("Usuário cadastrado com sucesso.", data);
        return ResponseEntity.status(201).body(response);
    }
}
