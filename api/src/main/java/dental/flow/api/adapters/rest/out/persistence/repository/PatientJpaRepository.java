package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.adapters.rest.out.persistence.entity.PatientEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface PatientJpaRepository extends JpaRepository<PatientEntity, Long> {
    Boolean existsByClinic_IdAndCpf(Long clinicId, String cpf);

    List<PatientEntity> findByClinic_Id(Long clinicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PatientEntity> findByIdAndClinic_Id(Long id, Long clinicId);
}
