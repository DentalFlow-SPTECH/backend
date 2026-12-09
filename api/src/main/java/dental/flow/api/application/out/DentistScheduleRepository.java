package dental.flow.api.application.out;

import dental.flow.api.domain.dentist.DentistSchedule.*;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

public interface DentistScheduleRepository {
    void lockDentist(Long clinicId, Long dentistId);
    List<WorkHours> hours(Long dentistId);
    List<Block> blocks(Long dentistId, LocalDateTime start, LocalDateTime end);
    List<Booking> upcomingBookings(Long clinicId, Long dentistId, LocalDateTime now);
    void replaceHours(Long dentistId, List<WorkHours> hours);
    Block addBlock(Long dentistId, Block block);
    boolean deleteBlock(Long dentistId, Long blockId);
    Performance performance(Long clinicId, Long dentistId, YearMonth month);
}
