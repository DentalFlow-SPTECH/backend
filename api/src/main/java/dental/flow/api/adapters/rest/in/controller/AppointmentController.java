package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.request.RegisterAppointmentRequestDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.adapters.rest.in.controller.dto.response.AppointmentResponseDTO;
import dental.flow.api.adapters.rest.in.controller.mapper.AppointmentWebMapper;
import dental.flow.api.application.service.RegisterAppointmentService;
import dental.flow.api.boot.security.ClinicAccess;
import dental.flow.api.boot.security.SecurityAuditService;
import dental.flow.api.domain.user.Permission;
import dental.flow.api.boot.exception.DomainException;
import dental.flow.api.boot.exception.Failures;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/appointment")
@Tag(name = "Agendamentos", description = "Cadastro, consulta e atualização da agenda da clínica")
public class AppointmentController {
    private final RegisterAppointmentService service;
    private final SecurityAuditService audit;

    public AppointmentController(RegisterAppointmentService service, SecurityAuditService audit) {
        this.service = service;
        this.audit = audit;
    }

    @PostMapping
    @Operation(summary = "Cadastrar um agendamento")
    public ResponseEntity<ApiResponse<AppointmentResponseDTO>> register(@RequestBody RegisterAppointmentRequestDTO requestDTO) {
        ClinicAccess.requireClinic(requestDTO.clinicId());
        if (requestDTO.status() != null && !requestDTO.status().isBlank() && !"AGENDADO".equalsIgnoreCase(requestDTO.status().trim())) {
            requireStatusPermission(requestDTO.status());
        }
        var actor = ClinicAccess.currentUser().userId();
        AppointmentResponseDTO data = service.register(AppointmentWebMapper.toCommand(requestDTO, actor));
        audit.recordMutation("agendamento", "CADASTRO_CRIADO", data.id(), actor);
        return ResponseEntity.status(201).body(ApiResponse.created("Agendamento cadastrado com sucesso.", data));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar um agendamento")
    public ResponseEntity<ApiResponse<AppointmentResponseDTO>> getById(@PathVariable Long id) {
        AppointmentResponseDTO data = service.getById(id);
        ClinicAccess.requireClinic(data.clinicId());
        return ResponseEntity.ok(ApiResponse.ok("Agendamento consultado com sucesso.", data));
    }

    @GetMapping
    @Operation(summary = "Listar a agenda por data e dentista")
    public ResponseEntity<ApiResponse<List<AppointmentResponseDTO>>> listByDateAndDentist(
            @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Long dentistId
    ) {
        Long clinicId = ClinicAccess.currentUser().clinicId();
        if (date != null && (from != null || to != null)) {
            throw new DomainException(Failures.DOMAIN_ERROR, "Escolha uma data ou um intervalo.");
        }
        List<AppointmentResponseDTO> data = date != null
                ? service.listByDateAndDentist(date, clinicId, dentistId)
                : service.listByPeriod(from, to, clinicId, dentistId);
        return ResponseEntity.ok(ApiResponse.ok("Agendamentos consultados com sucesso.", data));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Atualizar um agendamento")
    public ResponseEntity<ApiResponse<AppointmentResponseDTO>> update(@PathVariable Long id,
                                                                      @RequestBody RegisterAppointmentRequestDTO requestDTO) {
        ClinicAccess.requireClinic(requestDTO.clinicId());
        AppointmentResponseDTO data = service.update(id, AppointmentWebMapper.toCommand(requestDTO), AppointmentController::requireStatusPermission);
        audit.recordMutation("agendamento", "CADASTRO_EDITADO", id, ClinicAccess.currentUser().userId());
        return ResponseEntity.ok(ApiResponse.ok("Agendamento atualizado com sucesso.", data));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Atualizar o status de um agendamento")
    public ResponseEntity<ApiResponse<AppointmentResponseDTO>> updateStatus(@PathVariable Long id,
                                                                            @RequestParam String status) {
        requireStatusPermission(status);
        AppointmentResponseDTO data = service.updateStatus(id, status, ClinicAccess.requireClinic(null));
        audit.recordMutation("agendamento", "STATUS_ALTERADO", id, ClinicAccess.currentUser().userId());
        return ResponseEntity.ok(ApiResponse.ok("Status do agendamento atualizado com sucesso.", data));
    }

    private static void requireStatusPermission(String status) {
        ClinicAccess.requirePermission(switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "CANCELADO" -> Permission.APPOINTMENT_CANCEL;
            case "FALTOU" -> Permission.APPOINTMENT_MISSED;
            default -> Permission.APPOINTMENT_STATUS;
        });
    }
}
