package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.application.service.SystemBackups;
import dental.flow.api.boot.security.ClinicAccess;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OwnerBackupStatusController {
    private final SystemBackups backups;

    public OwnerBackupStatusController(SystemBackups backups) {
        this.backups = backups;
    }

    @GetMapping("/dashboard/backup-status")
    public ApiResponse<Status> status() {
        var user = ClinicAccess.currentUser();
        boolean owner = user.clinics().stream().anyMatch(clinic -> clinic.owner());
        return ApiResponse.ok("Estado da cópia consultado.", new Status(owner && backups.missedYesterday()));
    }

    public record Status(boolean failed) {}
}
