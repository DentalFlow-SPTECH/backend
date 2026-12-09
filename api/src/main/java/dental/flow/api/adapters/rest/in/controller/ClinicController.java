package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.request.RegisterClinicRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicResponseDTO;
import dental.flow.api.adapters.rest.in.controller.mapper.ClinicWebMapper;
import dental.flow.api.application.service.RegisterClinicService;
import dental.flow.api.application.service.ManageClinicsService;
import dental.flow.api.boot.security.ClinicAccess;
import dental.flow.api.boot.security.SecurityAuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/clinic")
@Tag(name = "Clínicas", description = "Cadastro e manutenção das clínicas")
public class ClinicController {

    private final RegisterClinicService registerClinicService;
    private final SecurityAuditService audit;
    private final ManageClinicsService management;

    public ClinicController(RegisterClinicService registerClinicService, SecurityAuditService audit, ManageClinicsService management) {
        this.registerClinicService = registerClinicService;
        this.audit = audit;
        this.management = management;
    }

    @PostMapping
    @Operation(summary = "Cadastrar uma clínica")
    public ResponseEntity<ApiResponse<ClinicResponseDTO>> register(@RequestBody RegisterClinicRequestDTO requestDTO) {
        ClinicResponseDTO data = management.create(ClinicAccess.currentUser(), ClinicWebMapper.toCommand(requestDTO));
        audit.recordMutation("clinica", "CADASTRO_CRIADO", data.id(), ClinicAccess.currentUser().userId());
        return ResponseEntity.status(201).body(ApiResponse.created("Clínica cadastrada com sucesso.", data));
    }

    @GetMapping("/{id}/members")
    public ApiResponse<ManageClinicsService.Members> members(@PathVariable Long id, @RequestParam(defaultValue = "") String search,
                                                             @RequestParam(defaultValue = "0") int offset) {
        return ApiResponse.ok("Vínculos consultados.", management.list(ClinicAccess.currentUser(), id, search, offset));
    }

    @PutMapping("/{id}/members/{userId}")
    public ResponseEntity<Void> grant(@PathVariable Long id, @PathVariable Long userId, @RequestBody MemberInput input) {
        management.grant(ClinicAccess.currentUser(), id, userId, input.dentistId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/members/{userId}")
    public ResponseEntity<Void> revoke(@PathVariable Long id, @PathVariable Long userId) {
        management.revoke(ClinicAccess.currentUser(), id, userId);
        return ResponseEntity.noContent().build();
    }

    public record MemberInput(Long dentistId) {}

    @GetMapping("/{id}")
    @Operation(summary = "Consultar uma clínica")
    public ResponseEntity<ApiResponse<ClinicResponseDTO>> getById(@PathVariable Long id) {
        ClinicAccess.requireClinic(id);
        ClinicResponseDTO data = registerClinicService.getById(id);
        return ResponseEntity.ok(ApiResponse.ok("Clínica consultada com sucesso.", data));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Atualizar uma clínica")
    public ResponseEntity<ApiResponse<ClinicResponseDTO>> update(@PathVariable Long id,
                                                                 @RequestBody RegisterClinicRequestDTO requestDTO) {
        ClinicAccess.requireClinic(id);
        ClinicResponseDTO data = registerClinicService.update(id, ClinicWebMapper.toCommand(requestDTO));
        audit.recordMutation("clinica", "CADASTRO_EDITADO", data.id(), ClinicAccess.currentUser().userId());
        return ResponseEntity.ok(ApiResponse.ok("Clínica atualizada com sucesso.", data));
    }
}
