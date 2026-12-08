package dental.flow.api.application.out;

import dental.flow.api.domain.appointment.Appointment;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface RegisterAppointmentRepository {
    String register(Appointment appointment);

    Optional<Appointment> findById(Long id);

    Optional<Appointment> findForUpdate(Long id, Long clinicId);

    List<Appointment> findByClinicIdAndDentistIdAndDate(Long clinicId, Long dentistId, LocalDate date);

    List<Appointment> findByPeriod(Long clinicId, Long dentistId, LocalDate from, LocalDate to);

    void validateBooking(Appointment appointment);

    Appointment update(Appointment appointment);
}
