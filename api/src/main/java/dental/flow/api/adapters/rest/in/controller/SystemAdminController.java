package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.adapters.rest.out.persistence.repository.SystemOperationsRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.SystemOperationsRepository.*;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.application.service.SystemBackups;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.boot.security.AuthService;
import dental.flow.api.boot.security.ClinicAccess;
import dental.flow.api.boot.security.SecurityAuditService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.lang.management.ManagementFactory;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/system")
public class SystemAdminController {
    private static final int PAGE_SIZE = 20;
    private final SystemOperationsRepository operations;
    private final SystemBackups backups;
    private final AuthService auth;
    private final UserJpaRepository users;
    private final SecurityAuditService audit;
    private final Clock clock;
    private final String version;

    public SystemAdminController(SystemOperationsRepository operations, SystemBackups backups, AuthService auth,
                                 UserJpaRepository users, SecurityAuditService audit, Clock clock,
                                 @Value("${dentalflow.build.version:local}") String version) {
        this.operations = operations;
        this.backups = backups;
        this.auth = auth;
        this.users = users;
        this.audit = audit;
        this.clock = clock;
        this.version = version;
    }

    @GetMapping("/overview")
    public ApiResponse<Overview> overview(@RequestParam(defaultValue = "24") int hours) {
        if (hours != 24 && hours != 168) {
            throw invalid("Escolha as últimas 24 horas ou os últimos 7 dias.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime since = now.minusHours(hours);
        long uptime = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;
        Long freeBytes = backups.freeBytes();
        Overview overview;
        try {
            long databaseBytes = operations.databaseBytes();
            var total = operations.metrics(since, Bucket.TOTAL).stream().findFirst().orElseGet(() -> new Metric("TOTAL", 0, 0, 0, 0));
            overview = new Overview(now, version, uptime, true, databaseBytes, freeBytes, total,
                    operations.metrics(since, hours == 24 ? Bucket.HOUR : Bucket.DAY), operations.metrics(since, Bucket.ROUTE), operations.errors(since));
        } catch (DataAccessException exception) {
            overview = new Overview(now, version, uptime, false, null, freeBytes, null, List.of(), List.of(), List.of());
        }
        return ApiResponse.ok("Estado do sistema consultado.", overview);
    }

    @GetMapping("/backups")
    public ApiResponse<BackupList> backups() {
        return ApiResponse.ok("Cópias consultadas.", new BackupList(backups.list(), backups.restoreStatus(), backups.schedule(),
                backups.events(), backups.rehearsalStatus(), backups.freeBytes()));
    }

    @PutMapping("/backups/schedule")
    public ApiResponse<SystemBackups.Schedule> schedule(@RequestBody SystemBackups.Schedule input) {
        backups.saveSchedule(input);
        audit.recordMutation("backup", "BACKUP_AGENDA_ALTERADA", 0L, ClinicAccess.currentUser().userId());
        return ApiResponse.ok("Agenda das cópias salva.", backups.schedule());
    }

    @PostMapping("/backups/rehearsal")
    public ResponseEntity<ApiResponse<String>> rehearse() {
        backups.requestRehearsal();
        audit.recordMutation("backup", "BACKUP_ENSAIO_PEDIDO", 0L, ClinicAccess.currentUser().userId());
        return ResponseEntity.accepted().body(ApiResponse.ok("Ensaio de restauração pedido.", "PENDING"));
    }

    @GetMapping("/backups/{name}/download")
    public ResponseEntity<Resource> download(@PathVariable String name) {
        var resource = new FileSystemResource(backups.requireBackup(name));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store").contentType(MediaType.parseMediaType("application/gzip")).body(resource);
    }

    @PostMapping("/backups/{name}/restore")
    public ResponseEntity<ApiResponse<String>> restore(@PathVariable String name, @RequestBody RestoreInput input) {
        backups.requestRestore(name, input.confirmation());
        var actor = ClinicAccess.currentUser().userId();
        audit.recordMutation("backup", "BACKUP_RESTAURAR", 0L, actor);
        return ResponseEntity.accepted().body(ApiResponse.ok("Restauração solicitada.", "PENDING"));
    }

    @GetMapping("/audit")
    public ApiResponse<Results<AuditRow>> audit(@RequestParam(required = false) Long person,
                                                @RequestParam(required = false) LocalDate from,
                                                @RequestParam(required = false) LocalDate to,
                                                @RequestParam(defaultValue = "0") int offset) {
        LocalDate end = to == null ? LocalDate.now(clock) : to;
        LocalDate start = from == null ? end.minusDays(6) : from;
        if (end.isBefore(start) || start.plusYears(1).isBefore(end) || offset < 0) {
            throw invalid("Escolha um período de até um ano, com início e fim válidos.");
        }
        return ApiResponse.ok("Auditoria consultada.", page(operations.audit(person, start.atStartOfDay(), end.plusDays(1).atStartOfDay(), offset)));
    }

    @GetMapping("/people")
    public ApiResponse<List<Person>> people(@RequestParam String search) {
        if (search.length() > 100) {
            throw invalid("A busca pode ter até 100 caracteres.");
        }
        return ApiResponse.ok("Pessoas consultadas.", search.isBlank() ? List.of() : operations.people(search.strip()));
    }

    @GetMapping("/sessions")
    public ApiResponse<Results<SessionRow>> sessions(@RequestParam(defaultValue = "0") int offset) {
        if (offset < 0) {
            throw invalid("Página inválida.");
        }
        return ApiResponse.ok("Sessões consultadas.", page(operations.sessions(LocalDateTime.now(clock), offset)));
    }

    @DeleteMapping("/sessions/{userId}")
    public ResponseEntity<Void> closeSessions(@PathVariable Long userId) {
        if (!users.existsById(userId)) {
            throw new NotFoundException(Failures.NOT_FOUND, "Conta não encontrada.");
        }
        auth.revokeAll(userId);
        audit.record("SESSOES_ENCERRADAS", userId, ClinicAccess.currentUser().userId(), null);
        return ResponseEntity.noContent().build();
    }

    private static <T> Results<T> page(List<T> items) {
        return new Results<>(items.stream().limit(PAGE_SIZE).toList(), items.size() > PAGE_SIZE);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(Failures.BUSINESS_FAILURE, message);
    }

    public record Overview(LocalDateTime checkedAt, String version, long uptimeSeconds, boolean databaseUp, Long databaseBytes,
                           Long backupFreeBytes, Metric total, List<Metric> trend, List<Metric> routes, List<RecentError> errors) {}
    public record RestoreInput(String confirmation) {}
    public record BackupList(List<SystemBackups.Backup> items, String restoreStatus, SystemBackups.Schedule schedule,
                             List<SystemBackups.Event> events, String rehearsalStatus, Long freeBytes) {}
    public record Results<T>(List<T> items, boolean more) {}
}
