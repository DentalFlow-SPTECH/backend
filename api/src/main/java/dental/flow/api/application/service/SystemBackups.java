package dental.flow.api.application.service;

import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class SystemBackups {
    private static final Pattern BACKUP_NAME = Pattern.compile("(daily|weekly|safety)-(\\d{8}-\\d{6})\\.sql\\.gz");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private final Path storage;
    private final Path control;
    private final Clock clock;

    public SystemBackups(@Value("${dentalflow.backup.directory:}") String storage,
                         @Value("${dentalflow.backup.control:}") String control, Clock clock) {
        this.storage = storage.isBlank() ? null : Path.of(storage);
        this.control = control.isBlank() ? null : Path.of(control);
        this.clock = clock;
    }

    public List<Backup> list() {
        if (storage == null || !Files.isDirectory(storage)) {
            return List.of();
        }
        try (var entries = Files.list(storage)) {
            return entries.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).map(SystemBackups::describe)
                    .filter(backup -> backup != null).sorted(Comparator.comparing(Backup::createdAt).reversed()).toList();
        } catch (IOException exception) {
            throw unavailable();
        }
    }

    private static Backup describe(Path path) {
        String name = path.getFileName().toString();
        var matched = BACKUP_NAME.matcher(name);
        if (!matched.matches() || !Files.isRegularFile(path.resolveSibling(name + ".meta"), LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        try {
            return new Backup(name, LocalDateTime.parse(matched.group(2), STAMP), Files.size(path), matched.group(1));
        } catch (DateTimeParseException | IOException exception) {
            return null;
        }
    }

    public Path requireBackup(String name) {
        if (storage == null || !BACKUP_NAME.matcher(name).matches()) {
            throw missingBackup();
        }
        Path path = storage.resolve(name);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || describe(path) == null) {
            throw missingBackup();
        }
        return path;
    }

    public Long freeBytes() {
        try {
            return storage == null ? null : Files.getFileStore(storage).getUsableSpace();
        } catch (IOException exception) {
            return null;
        }
    }

    public boolean missedYesterday() {
        if (control == null || !Files.isRegularFile(control.resolve("worker.started"))) {
            return false;
        }
        LocalDate yesterday = LocalDate.now(clock).minusDays(1);
        try {
            LocalDate started = LocalDate.parse(Files.readString(control.resolve("worker.started")).strip());
            return !started.isAfter(yesterday) && list().stream()
                    .noneMatch(backup -> "daily".equals(backup.kind()) && yesterday.equals(backup.createdAt().toLocalDate()));
        } catch (IOException | DateTimeParseException exception) {
            return false;
        }
    }

    public synchronized void requestRestore(String name, String confirmation) {
        if (!"RESTAURAR".equals(confirmation)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Digite RESTAURAR para confirmar a restauração.");
        }
        requireBackup(name);
        if (control == null || !Files.isRegularFile(control.resolve("worker.started")) || !Files.isWritable(control)) {
            throw unavailable();
        }
        if (Files.exists(control.resolve("restore.request")) || restoring()) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Uma restauração já está em andamento.");
        }
        Path temporary = null;
        try {
            temporary = Files.createTempFile(control, "restore-", ".tmp");
            Files.writeString(temporary, name + "\n");
            Files.move(temporary, control.resolve("restore.request"), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException exception) {
            throw unavailable();
        } finally {
            if (temporary != null) {
                try { Files.deleteIfExists(temporary); } catch (IOException ignored) { /* Próxima inicialização limpa temporários. */ }
            }
        }
    }

    public boolean restoring() {
        return control != null && Files.exists(control.resolve("restore.running"));
    }

    public void acknowledgeDrain() throws IOException {
        Files.writeString(control.resolve("restore.ready"), "ready\n");
    }

    public String restoreStatus() {
        if (control == null) {
            return "IDLE";
        }
        if (restoring()) {
            return "RUNNING";
        }
        if (Files.exists(control.resolve("restore.request"))) {
            return "PENDING";
        }
        try {
            String state = Files.readString(control.resolve("restore.status")).strip();
            return List.of("SUCCEEDED", "FAILED").contains(state) ? state : "IDLE";
        } catch (IOException exception) {
            return "IDLE";
        }
    }

    private static BusinessException unavailable() {
        return new BusinessException(Failures.BUSINESS_FAILURE, "O armazenamento de cópias não está disponível.");
    }

    private static NotFoundException missingBackup() {
        return new NotFoundException(Failures.NOT_FOUND, "Cópia de segurança não encontrada.");
    }

    public record Backup(String name, LocalDateTime createdAt, long bytes, String kind) {}
}
