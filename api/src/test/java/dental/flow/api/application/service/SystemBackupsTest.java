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

    @Test
    void scheduleIsValidatedWrittenForTheWorkerAndReadBack() throws Exception {
        SystemBackups backups = new SystemBackups(directory.toString(), directory.toString(), CLOCK);
        assertEquals(SystemBackups.DEFAULT_SCHEDULE, backups.schedule());
        var schedule = new SystemBackups.Schedule("02:30", 3, "05:15", 10, 2);
        assertThrows(BusinessException.class, () -> backups.saveSchedule(schedule));
        Files.writeString(directory.resolve("worker.started"), "2026-12-07\n");
        backups.saveSchedule(schedule);
        assertEquals("daily=02:30\nrehearsal_day=3\nrehearsal_time=05:15\nkeep_daily=10\nkeep_weekly=2\n",
                Files.readString(directory.resolve("schedule")));
        assertEquals(schedule, backups.schedule());
        assertThrows(BusinessException.class, () -> backups.saveSchedule(new SystemBackups.Schedule("24:00", 3, "05:15", 10, 2)));
        assertThrows(BusinessException.class, () -> backups.saveSchedule(new SystemBackups.Schedule("03:00", 8, "05:15", 10, 2)));
        assertThrows(BusinessException.class, () -> backups.saveSchedule(new SystemBackups.Schedule("03:00", 1, "5:15", 10, 2)));
        assertThrows(BusinessException.class, () -> backups.saveSchedule(new SystemBackups.Schedule("03:00", 1, "05:15", 2, 2)));
        assertThrows(BusinessException.class, () -> backups.saveSchedule(new SystemBackups.Schedule("03:00", 1, "05:15", 7, 13)));
        assertThrows(BusinessException.class, () -> backups.saveSchedule(null));
        Files.writeString(directory.resolve("schedule"), "daily=99:00\n");
        assertEquals(SystemBackups.DEFAULT_SCHEDULE, backups.schedule());
    }

    @Test
    void rehearsalIsQueuedOnceAndEventsAreReadNewestFirst() throws Exception {
        SystemBackups backups = new SystemBackups(directory.toString(), directory.toString(), CLOCK);
        assertEquals("IDLE", backups.rehearsalStatus());
        assertTrue(backups.events().isEmpty());
        Files.writeString(directory.resolve("worker.started"), "2026-12-07\n");
        assertThrows(BusinessException.class, backups::requestRehearsal);
        Files.writeString(directory.resolve(DAILY), "arquivo fictício");
        Files.writeString(directory.resolve(DAILY + ".meta"), "11\nsha\n");
        backups.requestRehearsal();
        assertEquals("PENDING", backups.rehearsalStatus());
        assertThrows(BusinessException.class, backups::requestRehearsal);
        Files.move(directory.resolve("rehearsal.request"), directory.resolve("rehearsal.running"));
        assertEquals("RUNNING", backups.rehearsalStatus());
        Files.writeString(directory.resolve("events.log"), String.join("\n",
                "2026-12-08T03:00:12\tdaily\tFAILED\t\t\tbanco indisponível",
                "linha inválida",
                "2026-12-08T03:05:02\tdaily\tOK\t" + DAILY + "\t4\t",
                "2026-12-08T04:10:00\trehearsal\tOK\t" + DAILY + "\t9\t24 tabelas e 310 linhas conferidas",
                "2026-12-08T05:00:00\tunknown\tOK\t\t\t") + "\n");
        var events = backups.events();
        assertEquals(List.of("rehearsal", "daily", "daily"), events.stream().map(SystemBackups.Event::kind).toList());
        assertEquals(9, events.get(0).seconds());
        assertFalse(events.get(2).ok());
        assertNull(events.get(2).backup());
        assertNull(SystemBackups.event("2026-13-08T03:00:12\tdaily\tOK\t\t\t"));
    }
}
