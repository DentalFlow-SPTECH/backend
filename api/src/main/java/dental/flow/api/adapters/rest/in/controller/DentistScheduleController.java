package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.application.service.DentistScheduleService;
import dental.flow.api.application.service.RegisterDentistService;
import dental.flow.api.boot.security.ClinicAccess;
import dental.flow.api.boot.security.SecurityAuditService;
import dental.flow.api.domain.dentist.DentistSchedule;
import dental.flow.api.domain.dentist.DentistSchedule.*;
import dental.flow.api.domain.user.Permission;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/dentist/{id}")
public class DentistScheduleController {
    private final DentistScheduleService service;
    private final RegisterDentistService dentists;
    private final SecurityAuditService audit;

    public DentistScheduleController(DentistScheduleService service, RegisterDentistService dentists, SecurityAuditService audit) {
        this.service = service;
        this.dentists = dentists;
        this.audit = audit;
    }

    @GetMapping("/schedule")
    public ApiResponse<DentistSchedule> schedule(@PathVariable Long id, @RequestParam(required = false) LocalDate from,
                                                 @RequestParam(required = false) LocalDate to) {
        requireAccess(id);
        return ApiResponse.ok("Horários consultados.", service.schedule(id, from, to));
    }

    @PutMapping("/work-hours")
    public ApiResponse<List<WorkHours>> workHours(@PathVariable Long id, @RequestBody List<WorkHours> hours) {
        long clinic = requireAccess(id);
        var saved = service.saveHours(clinic, id, hours);
        audit.recordMutation("dentista_jornada", "CADASTRO_EDITADO", id, ClinicAccess.currentUser().userId());
        return ApiResponse.ok("Jornada salva.", saved);
    }

    @PostMapping("/blocks")
    public ResponseEntity<ApiResponse<Block>> addBlock(@PathVariable Long id, @RequestBody Block block) {
        var saved = service.addBlock(requireAccess(id), id, block);
        audit.recordMutation("dentista_bloqueio", "CADASTRO_CRIADO", saved.id(), ClinicAccess.currentUser().userId());
        return ResponseEntity.status(201).body(ApiResponse.created("Bloqueio salvo.", saved));
    }

    @DeleteMapping("/blocks/{blockId}")
    public ResponseEntity<Void> deleteBlock(@PathVariable Long id, @PathVariable Long blockId) {
        service.deleteBlock(requireAccess(id), id, blockId);
        audit.recordMutation("dentista_bloqueio", "CADASTRO_REMOVIDO", blockId, ClinicAccess.currentUser().userId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/performance")
    public ApiResponse<Performance> performance(@PathVariable Long id, @RequestParam int year, @RequestParam int month) {
        var user = ClinicAccess.currentUser();
        if (!"DENTISTA".equals(user.accessLevel())) {
            throw new AccessDeniedException("Desempenho disponível somente para dentistas.");
        }
        ClinicAccess.requirePermission(Permission.DASHBOARD_READ);
        return ApiResponse.ok("Desempenho consultado.", service.performance(requireAccess(id), id, year, month));
    }

    private long requireAccess(Long id) {
        var user = ClinicAccess.currentUser();
        long clinic = ClinicAccess.requireClinic(dentists.getById(id).clinicId());
        if ("DENTISTA".equals(user.accessLevel()) && !user.clinicOwner() && !id.equals(user.dentistId())) {
            throw new AccessDeniedException("Acesso permitido somente à sua área de dentista.");
        }
        return clinic;
    }
}
