package dental.flow.api.domain.dentist;

import dental.flow.api.boot.exception.DomainException;
import dental.flow.api.boot.exception.Failures;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;

public record DentistSchedule(List<WorkHours> workHours, List<Block> blocks) {
    public record WorkHours(int weekday, LocalTime start, LocalTime end) {}
    public enum BlockType { FOLGA, FERIAS, AUSENCIA }
    public record Block(Long id, LocalDateTime start, LocalDateTime end, BlockType type, String reason) {}
    public record Booking(LocalDateTime start, LocalDateTime end) {}
    public record PerformanceMonth(YearMonth month, long visits, BigDecimal revenue, BigDecimal averageTicket,
                                   long missed, long cancelled, long newPatients) {}
    public record ProcedureCount(String name, long visits) {}
    public record Performance(List<PerformanceMonth> months, List<ProcedureCount> procedures) {}

    public static List<WorkHours> normalize(List<WorkHours> hours) {
        if (hours == null || hours.size() > 35) {
            throw invalid("Informe até 35 intervalos na jornada da semana.");
        }
        for (WorkHours interval : hours) {
            if (interval == null || interval.weekday() < 1 || interval.weekday() > 7 || interval.start() == null
                    || interval.end() == null || !interval.start().isBefore(interval.end())
                    || interval.start().getSecond() != 0 || interval.end().getSecond() != 0
                    || interval.start().getNano() != 0 || interval.end().getNano() != 0) {
                throw invalid("Informe o dia e horários válidos, com o início antes do fim de cada intervalo.");
            }
        }
        List<WorkHours> sorted = hours.stream().sorted(Comparator.comparingInt(WorkHours::weekday)
                .thenComparing(WorkHours::start)).toList();
        for (int i = 1; i < sorted.size(); i++) {
            WorkHours previous = sorted.get(i - 1);
            WorkHours current = sorted.get(i);
            if (previous.weekday() == current.weekday() && previous.end().isAfter(current.start())) {
                throw invalid("Separe os intervalos de trabalho do mesmo dia.");
            }
        }
        return sorted;
    }

    public static boolean withinWorkHours(List<WorkHours> hours, LocalDateTime start, LocalDateTime end) {
        if (hours.isEmpty()) {
            return true;
        }
        if (!start.toLocalDate().equals(end.toLocalDate())) {
            return false;
        }
        LocalTime coveredUntil = start.toLocalTime();
        for (WorkHours interval : hours) {
            if (interval.weekday() == start.getDayOfWeek().getValue() && !interval.start().isAfter(coveredUntil)
                    && interval.end().isAfter(coveredUntil)) {
                coveredUntil = interval.end();
                if (!coveredUntil.isBefore(end.toLocalTime())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static Block newBlock(Block block) {
        if (block.start() == null || block.end() == null || !block.start().isBefore(block.end()) || block.type() == null
                || block.reason() == null || block.reason().isBlank() || block.reason().strip().length() > 160
                || block.start().getNano() != 0 || block.end().getNano() != 0) {
            throw invalid("Informe um período válido, o tipo e um motivo de até 160 caracteres.");
        }
        return new Block(null, block.start(), block.end(), block.type(), block.reason().strip());
    }

    private static DomainException invalid(String message) {
        return new DomainException(Failures.DOMAIN_ERROR, message);
    }
}
