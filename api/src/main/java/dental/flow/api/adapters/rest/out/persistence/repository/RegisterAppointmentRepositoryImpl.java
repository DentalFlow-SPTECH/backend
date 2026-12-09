package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.adapters.rest.out.persistence.entity.AppointmentEntity;
import dental.flow.api.adapters.rest.out.persistence.entity.PatientEntity;
import dental.flow.api.adapters.rest.out.persistence.entity.ProcedureEntity;
import dental.flow.api.adapters.rest.out.persistence.mapper.AppointmentPersistenceMapper;
import dental.flow.api.application.out.RegisterAppointmentRepository;
import dental.flow.api.application.out.DentistScheduleRepository;
import dental.flow.api.boot.exception.DatabaseException;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.domain.appointment.Appointment;
import dental.flow.api.domain.dentist.DentistSchedule;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public class RegisterAppointmentRepositoryImpl implements RegisterAppointmentRepository {
    private final AppointmentJpaRepository appointmentJpaRepository;
    private final PatientJpaRepository patients;
    private final DentistJpaRepository dentists;
    private final ProcedureJpaRepository procedures;
    private final DentistScheduleRepository schedule;

    public RegisterAppointmentRepositoryImpl(AppointmentJpaRepository appointmentJpaRepository,
                                             PatientJpaRepository patients, DentistJpaRepository dentists,
                                             ProcedureJpaRepository procedures, DentistScheduleRepository schedule) {
        this.appointmentJpaRepository = appointmentJpaRepository;
        this.patients = patients;
        this.dentists = dentists;
        this.procedures = procedures;
        this.schedule = schedule;
    }

    @Override
    public String register(Appointment appointment) {
        try {
            AppointmentEntity entity = AppointmentPersistenceMapper.toEntity(appointment);
            AppointmentEntity saved = appointmentJpaRepository.saveAndFlush(entity);
            return "Appointment id:" + saved.getId() + " registered successfully";
        } catch (DataAccessException e) {
            throw new DatabaseException(Failures.DATABASE_ERROR, "Error registering appointment: " + e.getMessage());
        }
    }

    @Override
    public Optional<Appointment> findById(Long id) {
        return appointmentJpaRepository.findById(id).map(AppointmentPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Appointment> findForUpdate(Long id, Long clinicId) {
        return appointmentJpaRepository.findByIdAndClinic_Id(id, clinicId).map(AppointmentPersistenceMapper::toDomain);
    }

    @Override
    public List<Appointment> findByClinicIdAndDentistIdAndDate(Long clinicId, Long dentistId, LocalDate date) {
        return findByPeriod(clinicId, dentistId, date, date);
    }

    @Override
    public List<Appointment> findByPeriod(Long clinicId, Long dentistId, LocalDate from, LocalDate to) {
        List<AppointmentEntity> entities = appointmentJpaRepository.findInPeriod(
                clinicId, dentistId, from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        return entities.stream().map(AppointmentPersistenceMapper::toDomain).toList();
    }

    @Override
    public void validateBooking(Appointment appointment) {
        Long clinicId = appointment.getClinicId();
        PatientEntity patient = patients.findByIdAndClinic_Id(appointment.getPatientId(), clinicId)
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Paciente não encontrado."));
        if (!patient.isActive()) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Reative o paciente antes de agendar uma consulta.");
        }
        // O mesmo dentista é bloqueado até gravar a consulta, inclusive em duas requisições simultâneas.
        dentists.findByIdAndClinic_Id(appointment.getDentistId(), clinicId)
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Dentista não encontrado."));
        ProcedureEntity procedure = procedures.findById(appointment.getProcedureId())
                .filter(found -> clinicId.equals(found.getClinicId()))
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Procedimento não encontrado."));
        if (List.of("CANCELADO", "FALTOU").contains(appointment.getStatus())) {
            return;
        }
        Integer configuredMinutes = procedure.getDurationMinutes();
        int minutes = configuredMinutes != null && configuredMinutes > 0 ? configuredMinutes : 30;
        var start = appointment.getScheduledAt();
        var end = start.plusMinutes(minutes);
        if (!DentistSchedule.withinWorkHours(schedule.hours(appointment.getDentistId()), start, end)) {
            throw new BusinessException(Failures.APPOINTMENT_UNAVAILABLE, "Escolha um horário que caiba na jornada do dentista.");
        }
        if (!schedule.blocks(appointment.getDentistId(), start, end).isEmpty()) {
            throw new BusinessException(Failures.APPOINTMENT_UNAVAILABLE, "O dentista tem um bloqueio nesse período. Escolha outro horário.");
        }
        Long id = appointment.getId() == null ? 0L : appointment.getId();
        if (appointmentJpaRepository.overlapping(clinicId, appointment.getDentistId(), id, start, end) > 0) {
            throw new BusinessException(Failures.APPOINTMENT_CONFLICT, Failures.APPOINTMENT_CONFLICT.getMessage());
        }
    }

    @Override
    public Appointment update(Appointment appointment) {
        try {
            AppointmentEntity entity = AppointmentPersistenceMapper.toEntity(appointment);
            entity.setId(appointment.getId());
            return AppointmentPersistenceMapper.toDomain(appointmentJpaRepository.saveAndFlush(entity));
        } catch (DataAccessException e) {
            throw new DatabaseException(Failures.DATABASE_ERROR, "Error updating appointment: " + e.getMessage());
        }
    }
}
