package dental.flow.api.domain;

import dental.flow.api.boot.exception.DomainException;
import dental.flow.api.domain.dentist.DentistSchedule;
import dental.flow.api.domain.dentist.DentistSchedule.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DentistScheduleTest {
    private static final LocalDateTime MONDAY = LocalDateTime.parse("2026-12-07T08:00");

    @Test
    void acceptsAdjacentIntervalsAndRejectsCrossingAGapOrNonWorkingDay() {
        var first = hours(1, "08:00", "10:00");
        var second = hours(1, "10:00", "12:00");
        var afternoon = hours(1, "13:00", "17:00");
        var schedule = DentistSchedule.normalize(List.of(afternoon, second, first));
        assertEquals(List.of(first, second, afternoon), schedule);
        assertTrue(DentistSchedule.withinWorkHours(schedule, MONDAY, MONDAY.plusHours(4)));
        assertFalse(DentistSchedule.withinWorkHours(schedule, MONDAY.plusHours(3), MONDAY.plusHours(6)));
        assertFalse(DentistSchedule.withinWorkHours(schedule, MONDAY.minusMinutes(1), MONDAY.plusMinutes(1)));
        assertFalse(DentistSchedule.withinWorkHours(schedule, MONDAY, MONDAY.plusDays(1)));
        assertFalse(DentistSchedule.withinWorkHours(schedule, MONDAY.plusDays(1), MONDAY.plusDays(1).plusHours(1)));
        assertTrue(DentistSchedule.withinWorkHours(List.of(), MONDAY, MONDAY.plusDays(1)));
    }

    @Test
    void rejectsMalformedOrOverlappingIntervals() {
        assertThrows(DomainException.class, () -> DentistSchedule.normalize(null));
        assertThrows(DomainException.class, () -> DentistSchedule.normalize(Collections.nCopies(36, hours(1, "08:00", "09:00"))));
        for (WorkHours interval : Arrays.asList(null, hours(0, "08:00", "09:00"), hours(8, "08:00", "09:00"),
                new WorkHours(1, null, LocalTime.NOON), new WorkHours(1, LocalTime.NOON, null), hours(1, "12:00", "11:00"),
                hours(1, "08:00:02", "09:00"), hours(1, "08:00", "09:00:02"), hours(1, "08:00:00.5", "09:00"),
                hours(1, "08:00", "09:00:00.5"))) {
            assertThrows(DomainException.class, () -> DentistSchedule.normalize(Collections.singletonList(interval)));
        }
        assertThrows(DomainException.class, () -> DentistSchedule.normalize(List.of(hours(1, "08:00", "12:00"), hours(1, "11:00", "13:00"))));
    }

    @Test
    void validatesBlockBoundsTypeAndReason() {
        var end = MONDAY.plusHours(1);
        var block = DentistSchedule.newBlock(new Block(500L, MONDAY, end, BlockType.FOLGA, " Curso "));
        assertNull(block.id());
        assertEquals("Curso", block.reason());
        for (var invalid : List.of(new Block(null, null, end, BlockType.FOLGA, "Curso"),
                new Block(null, MONDAY, null, BlockType.FOLGA, "Curso"), new Block(null, end, end, BlockType.FOLGA, "Curso"),
                new Block(null, MONDAY, end, null, "Curso"), new Block(null, MONDAY, end, BlockType.FOLGA, null),
                new Block(null, MONDAY, end, BlockType.FOLGA, " "), new Block(null, MONDAY, end, BlockType.FOLGA, "a".repeat(161)),
                new Block(null, MONDAY.plusNanos(1), end, BlockType.FOLGA, "Curso"),
                new Block(null, MONDAY, end.plusNanos(1), BlockType.FOLGA, "Curso"))) {
            assertThrows(DomainException.class, () -> DentistSchedule.newBlock(invalid));
        }
    }

    private static WorkHours hours(int day, String start, String end) {
        return new WorkHours(day, LocalTime.parse(start), LocalTime.parse(end));
    }
}
