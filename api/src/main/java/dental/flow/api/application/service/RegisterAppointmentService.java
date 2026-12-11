package dental.flow.api.application.service;

import dental.flow.api.adapters.rest.in.controller.dto.response.AppointmentResponseDTO;
import dental.flow.api.application.command.RegisterAppointmentCommand;
import dental.flow.api.application.in.RegisterAppointmentUseCase;
import dental.flow.api.application.out.RegisterAppointmentRepository;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.DomainException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.domain.appointment.Appointment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

@Service
public class RegisterAppointmentService implements RegisterAppointmentUseCase {
    private final RegisterAppointmentRepository repository;
    private final Clock clock;

    public RegisterAppointmentService(RegisterAppointmentRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentResponseDTO register(RegisterAppointmentCommand command) {
        Appointment appointment = new Appointment(
                command.clinicId(),
                command.patientId(),
                command.dentistId(),
                command.procedureId(),
                command.userId(),
                command.scheduledAt(),
                command.status(),
                command.notes()
        );

        validateNewBooking(appointment);
        String message = repository.register(appointment);
        Long id = extractId(message);
        Appointment saved = repository.findById(id)
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Agendamento não encontrado após cadastro."));
        return AppointmentResponseDTO.from(saved);
    }

    @Override
    public AppointmentResponseDTO getById(Long id) {
        Appointment appointment = repository.findById(id)
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Agendamento não encontrado."));
        return AppointmentResponseDTO.from(appointment);
    }

    @Override
    public List<AppointmentResponseDTO> listByDateAndDentist(LocalDate date, Long clinicId, Long dentistId) {
        return listed(repository.findByClinicIdAndDentistIdAndDate(clinicId, dentistId, date));
    }

    @Override
    public List<AppointmentResponseDTO> listByPeriod(LocalDate from, LocalDate to, Long clinicId, Long dentistId) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= 31) {
            throw new DomainException(Failures.DOMAIN_ERROR, "Informe um intervalo de até 31 dias, com começo e fim.");
        }
        return listed(repository.findByPeriod(clinicId, dentistId, from, to));
    }

    private List<AppointmentResponseDTO> listed(List<Appointment> appointments) {
        return appointments.stream()
                .sorted(Comparator.comparing(Appointment::getScheduledAt).thenComparing(Appointment::getId))
                .map(AppointmentResponseDTO::from)
                .toList();
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentResponseDTO update(Long id, RegisterAppointmentCommand command) {
        return update(id, command, status -> {});
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentResponseDTO update(Long id, RegisterAppointmentCommand command, Consumer<String> authorizeStatus) {
        Appointment existing = repository.findForUpdate(id, command.clinicId())
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Agendamento não encontrado."));

        Appointment appointment = new Appointment(
                command.clinicId(),
                command.patientId(),
                command.dentistId(),
                command.procedureId(),
                existing.getUserId(),
                command.scheduledAt(),
                command.status() == null || command.status().isBlank() ? existing.getStatus() : command.status(),
                command.notes()
        );
        appointment.setId(existing.getId());

        if (!existing.getStatus().equals(appointment.getStatus())) {
            requireOpen(existing);
            authorizeStatus.accept(appointment.getStatus());
        }

        if (!existing.getDentistId().equals(appointment.getDentistId())
                || !existing.getScheduledAt().equals(appointment.getScheduledAt())
                || !existing.getProcedureId().equals(appointment.getProcedureId())
                || !existing.getPatientId().equals(appointment.getPatientId())
                || (!occupiesSlot(existing) && occupiesSlot(appointment))) {
            validateNewBooking(appointment);
        }

        return AppointmentResponseDTO.from(repository.update(appointment));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentResponseDTO updateStatus(Long id, String status, Long clinicId) {
        Appointment appointment = repository.findForUpdate(id, clinicId)
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Agendamento não encontrado."));
        requireOpen(appointment);
        appointment.setStatus(status);
        return AppointmentResponseDTO.from(repository.update(appointment));
    }

    private void validateNewBooking(Appointment appointment) {
        repository.validateBooking(appointment);
        if (appointment.getScheduledAt().isBefore(LocalDateTime.now(clock))) {
            throw new BusinessException(Failures.APPOINTMENT_UNAVAILABLE,
                    "Esse horário já passou. Escolha outro horário para a consulta.");
        }
    }

    private static boolean occupiesSlot(Appointment appointment) {
        return !List.of("CANCELADO", "FALTOU").contains(appointment.getStatus());
    }

    private static void requireOpen(Appointment appointment) {
        if (!occupiesSlot(appointment)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Não é possível reabrir um agendamento cancelado ou faltoso.");
        }
    }

    private Long extractId(String message) {
        String digits = message.replaceAll("[^0-9]", "");
        return digits.isBlank() ? null : Long.valueOf(digits);
    }
}
