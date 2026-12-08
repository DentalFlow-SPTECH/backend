package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.adapters.rest.out.persistence.entity.AppointmentEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AppointmentJpaRepository extends JpaRepository<AppointmentEntity, Long> {
    @Query("""
            select a from AppointmentEntity a
            where a.clinic.id = :clinicId and (:dentistId is null or a.dentist.id = :dentistId)
              and a.scheduledAt >= :start and a.scheduledAt < :end
            """)
    List<AppointmentEntity> findInPeriod(Long clinicId, Long dentistId, LocalDateTime start, LocalDateTime end);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AppointmentEntity> findByIdAndClinic_Id(Long id, Long clinicId);

    @Query(value = """
            SELECT COUNT(*) FROM agendamento a
            JOIN procedimento p ON p.id_procedimento = a.id_procedimento
            WHERE a.id_clinica = :clinicId AND a.id_dentista = :dentistId
              AND a.id_agendamento <> :otherThan
              AND a.status NOT IN ('CANCELADO', 'FALTOU')
              AND a.data_hora < :end
              AND TIMESTAMPADD(MINUTE, IF(p.duracao_minutos > 0, p.duracao_minutos, 30), a.data_hora) > :start
            """, nativeQuery = true)
    long overlapping(Long clinicId, Long dentistId, Long otherThan, LocalDateTime start, LocalDateTime end);
}
