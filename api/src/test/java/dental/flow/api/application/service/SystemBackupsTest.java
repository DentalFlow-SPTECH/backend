package dental.flow.api.application.service;

import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SystemBackupsTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-09T15:00:00Z"), ZoneOffset.UTC);
    private static final String DAILY = "daily-20261208-030000.sql.gz";
    @TempDir Path directory;

    @Test
    void exposesCompleteBackupsAndReportsAMissedDay() throws Exception {
        SystemBackups backups = new SystemBackups(directory.toString(), directory.toString(), CLOCK);
        assertTrue(backups.list().isEmpty());
        assertFalse(backups.missedYesterday());
        Files.writeString(directory.resolve("worker.started"), "2026-12-07\n");
        assertTrue(backups.missedYesterday());
        Files.writeString(directory.resolve(DAILY), "arquivo fictício");
        assertTrue(backups.list().isEmpty());
        Files.writeString(directory.resolve(DAILY + ".meta"), "11\nsha\n");
        Files.writeString(directory.resolve("weekly-20269999-030000.sql.gz"), "inválida");
        Files.writeString(directory.resolve("weekly-20269999-030000.sql.gz.meta"), "11\nsha\n");
        assertEquals(List.of(DAILY), backups.list().stream().map(SystemBackups.Backup::name).toList());
        assertFalse(backups.missedYesterday());
        assertTrue(backups.freeBytes() > 0);
        assertEquals(directory.resolve(DAILY), backups.requireBackup(DAILY));
        assertThrows(NotFoundException.class, () -> backups.requireBackup("../" + DAILY));
    }

    @Test
    void queuesOneRestoreAndExposesWorkerStatus() throws Exception {
        SystemBackups backups = new SystemBackups(directory.toString(), directory.toString(), CLOCK);
        Files.writeString(directory.resolve(DAILY), "arquivo fictício");
        Files.writeString(directory.resolve(DAILY + ".meta"), "11\nsha\n");
        assertEquals("IDLE", backups.restoreStatus());
        assertThrows(BusinessException.class, () -> backups.requestRestore(DAILY, "restaurar"));
        assertThrows(BusinessException.class, () -> backups.requestRestore(DAILY, "RESTAURAR"));
        Files.writeString(directory.resolve("worker.started"), "2026-12-07\n");
        backups.requestRestore(DAILY, "RESTAURAR");
        assertEquals("PENDING", backups.restoreStatus());
        assertThrows(BusinessException.class, () -> backups.requestRestore(DAILY, "RESTAURAR"));
        Files.move(directory.resolve("restore.request"), directory.resolve("restore.running"));
        assertEquals("RUNNING", backups.restoreStatus());
        backups.acknowledgeDrain();
        assertEquals("ready\n", Files.readString(directory.resolve("restore.ready")));
        assertThrows(BusinessException.class, () -> backups.requestRestore(DAILY, "RESTAURAR"));
        Files.delete(directory.resolve("restore.running"));
        Files.writeString(directory.resolve("restore.status"), "FAILED\n");
        assertEquals("FAILED", backups.restoreStatus());
        Files.writeString(directory.resolve("restore.status"), "SUCCEEDED\n");
        assertEquals("SUCCEEDED", backups.restoreStatus());
    }
}
