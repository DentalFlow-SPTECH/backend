package dental.flow.api.application.service;

import dental.flow.api.application.out.DentistScheduleRepository;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.DomainException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.domain.dentist.DentistSchedule;
import dental.flow.api.domain.dentist.DentistSchedule.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class DentistScheduleService {
    private static final DateTimeFormatter BOOKING_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final DentistScheduleRepository repository;
    private final Clock clock;

    public DentistScheduleService(DentistScheduleRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DentistSchedule schedule(Long dentistId, LocalDate from, LocalDate to) {
        if ((from == null) != (to == null) || from != null && (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= 31)) {
            throw new DomainException(Failures.DOMAIN_ERROR, "Informe um intervalo de até 31 dias, com começo e fim.");
        }
        LocalDateTime start = from == null ? LocalDate.now(clock).atStartOfDay() : from.atStartOfDay();
        LocalDateTime end = to == null ? LocalDate.of(9999, 12, 31).atStartOfDay() : to.plusDays(1).atStartOfDay();
        return new DentistSchedule(repository.hours(dentistId), repository.blocks(dentistId, start, end));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<WorkHours> saveHours(Long clinicId, Long dentistId, List<WorkHours> hours) {
        List<WorkHours> normalized = DentistSchedule.normalize(hours);
        repository.lockDentist(clinicId, dentistId);
        var conflicting = repository.upcomingBookings(clinicId, dentistId, LocalDateTime.now(clock)).stream()
                .filter(booking -> !DentistSchedule.withinWorkHours(normalized, booking.start(), booking.end())).toList();
        requireNoBookings(conflicting);
        repository.replaceHours(dentistId, normalized);
        return normalized;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Block addBlock(Long clinicId, Long dentistId, Block input) {
        Block block = DentistSchedule.newBlock(input);
        repository.lockDentist(clinicId, dentistId);
        if (!repository.blocks(dentistId, block.start(), block.end()).isEmpty()) {
            throw new BusinessException(Failures.APPOINTMENT_CONFLICT, "Já existe um bloqueio nesse período.");
        }
        var conflicting = repository.upcomingBookings(clinicId, dentistId, block.start()).stream()
                .filter(booking -> booking.start().isBefore(block.end())).toList();
        requireNoBookings(conflicting);
        return repository.addBlock(dentistId, block);
    }

    @Transactional
    public void deleteBlock(Long clinicId, Long dentistId, Long blockId) {
        repository.lockDentist(clinicId, dentistId);
        if (!repository.deleteBlock(dentistId, blockId)) {
            throw new NotFoundException(Failures.NOT_FOUND, "Bloqueio não encontrado.");
        }
    }

    @Transactional(readOnly = true)
    public Performance performance(Long clinicId, Long dentistId, int year, int month) {
        if (year < 1901 || year > 2100 || month < 1 || month > 12) {
            throw new DomainException(Failures.DOMAIN_ERROR, "Escolha um mês válido.");
        }
        return repository.performance(clinicId, dentistId, YearMonth.of(year, month));
    }

    private static void requireNoBookings(List<Booking> conflicting) {
        if (!conflicting.isEmpty()) {
            String times = String.join(", ", conflicting.stream().limit(10).map(booking -> booking.start().format(BOOKING_TIME)).toList());
            String more = conflicting.size() > 10 ? " e mais " + (conflicting.size() - 10) : "";
            throw new BusinessException(Failures.APPOINTMENT_CONFLICT, "Remarque as consultas nestes horários antes de salvar: " + times + more + ".");
        }
    }
}
