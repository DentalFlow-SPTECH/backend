package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.adapters.rest.out.persistence.entity.DentistEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface DentistJpaRepository extends JpaRepository<DentistEntity, Long> {
    Boolean existsByCroAndClinic_Id(String cro, Long clinicId);

    List<DentistEntity> findByClinic_Id(Long clinicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DentistEntity> findByIdAndClinic_Id(Long id, Long clinicId);
}
