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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class SystemBackups {
    private static final Pattern BACKUP_NAME = Pattern.compile("(daily|weekly|safety)-(\\d{8}-\\d{6})\\.sql\\.gz");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Pattern TIME = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");
    private static final Pattern EVENT_KIND = Pattern.compile("daily|rehearsal|restore");
    public static final Schedule DEFAULT_SCHEDULE = new Schedule("03:00", 7, "04:00", 7, 4);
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

    /** Agenda lida pelo serviço de cópias (infra/docker/backup/backup.sh) a cada volta. */
    public Schedule schedule() {
        if (control == null) {
            return DEFAULT_SCHEDULE;
        }
        try {
            Map<String, String> values = new LinkedHashMap<>();
            for (String line : Files.readAllLines(control.resolve("schedule"))) {
                int equals = line.indexOf('=');
                if (equals > 0) {
                    values.put(line.substring(0, equals).strip(), line.substring(equals + 1).strip());
                }
            }
            var schedule = new Schedule(values.get("daily"), Integer.parseInt(values.get("rehearsal_day")), values.get("rehearsal_time"),
                    Integer.parseInt(values.get("keep_daily")), Integer.parseInt(values.get("keep_weekly")));
            return problem(schedule) == null ? schedule : DEFAULT_SCHEDULE;
        } catch (IOException | RuntimeException exception) {
            return DEFAULT_SCHEDULE;
        }
    }

    public synchronized void saveSchedule(Schedule schedule) {
        String problem = problem(schedule);
        if (problem != null) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, problem);
        }
        requireWorker();
        writeAtomically("schedule", "daily=%s\nrehearsal_day=%d\nrehearsal_time=%s\nkeep_daily=%d\nkeep_weekly=%d\n".formatted(
                schedule.dailyTime(), schedule.rehearsalDay(), schedule.rehearsalTime(), schedule.keepDaily(), schedule.keepWeekly()));
    }

    static String problem(Schedule schedule) {
        if (schedule == null || schedule.dailyTime() == null || !TIME.matcher(schedule.dailyTime()).matches()
                || schedule.rehearsalTime() == null || !TIME.matcher(schedule.rehearsalTime()).matches()) {
            return "Informe os horários no formato 00:00.";
        }
        if (schedule.rehearsalDay() < 1 || schedule.rehearsalDay() > 7) {
            return "Escolha o dia da semana do ensaio.";
        }
        if (schedule.keepDaily() < 3 || schedule.keepDaily() > 30) {
            return "Guarde de 3 a 30 cópias diárias.";
        }
        if (schedule.keepWeekly() < 0 || schedule.keepWeekly() > 12) {
            return "Guarde até 12 cópias semanais.";
        }
        return null;
    }

    public synchronized void requestRehearsal() {
        requireWorker();
        if (Files.exists(control.resolve("rehearsal.request")) || Files.exists(control.resolve("rehearsal.running"))) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Um ensaio de restauração já está em andamento.");
        }
        if (list().stream().noneMatch(backup -> !"safety".equals(backup.kind()))) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Ainda não há cópia para ensaiar.");
        }
        writeAtomically("rehearsal.request", LocalDateTime.now(clock).format(STAMP) + "\n");
    }

    public String rehearsalStatus() {
        if (control == null) {
            return "IDLE";
        }
        if (Files.exists(control.resolve("rehearsal.running"))) {
            return "RUNNING";
        }
        return Files.exists(control.resolve("rehearsal.request")) ? "PENDING" : "IDLE";
    }

    /** Histórico do serviço de cópias: cópias diárias, ensaios e restaurações, do mais novo para o mais antigo. */
    public List<Event> events() {
        if (control == null || !Files.isRegularFile(control.resolve("events.log"), LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        try {
            List<String> lines = Files.readAllLines(control.resolve("events.log"));
            List<Event> events = new ArrayList<>();
            for (int index = lines.size() - 1; index >= 0 && events.size() < 40; index--) {
                Event event = event(lines.get(index));
                if (event != null) {
                    events.add(event);
                }
            }
            return events;
        } catch (IOException exception) {
            return List.of();
        }
    }

    static Event event(String line) {
        String[] parts = line.split("\t", -1);
        if (parts.length != 6 || !EVENT_KIND.matcher(parts[1]).matches() || !List.of("OK", "FAILED").contains(parts[2])) {
            return null;
        }
        try {
            String backup = BACKUP_NAME.matcher(parts[3]).matches() ? parts[3] : null;
            Integer seconds = parts[4].isBlank() ? null : Integer.valueOf(parts[4]);
            String detail = parts[5].length() > 200 ? parts[5].substring(0, 200) : parts[5];
            return new Event(LocalDateTime.parse(parts[0]), parts[1], "OK".equals(parts[2]), backup, seconds, detail);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private void requireWorker() {
        if (control == null || !Files.isRegularFile(control.resolve("worker.started")) || !Files.isWritable(control)) {
            throw unavailable();
        }
    }

    private void writeAtomically(String file, String content) {
        Path temporary = null;
        try {
            temporary = Files.createTempFile(control, file + "-", ".tmp");
            Files.writeString(temporary, content);
            Files.move(temporary, control.resolve(file), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            throw unavailable();
        } finally {
            if (temporary != null) {
                try { Files.deleteIfExists(temporary); } catch (IOException ignored) { /* Próxima inicialização limpa temporários. */ }
            }
        }
    }

    private static BusinessException unavailable() {
        return new BusinessException(Failures.BUSINESS_FAILURE, "O armazenamento de cópias não está disponível.");
    }

    private static NotFoundException missingBackup() {
        return new NotFoundException(Failures.NOT_FOUND, "Cópia de segurança não encontrada.");
    }

    public record Backup(String name, LocalDateTime createdAt, long bytes, String kind) {}
    public record Schedule(String dailyTime, int rehearsalDay, String rehearsalTime, int keepDaily, int keepWeekly) {}
    public record Event(LocalDateTime at, String kind, boolean ok, String backup, Integer seconds, String detail) {}
}
