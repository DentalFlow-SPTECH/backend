package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface UserJpaRepository extends JpaRepository<UserEntity, Long> {
    Boolean existsByLogin(String login);

    Optional<UserEntity> findByLogin(String login);

    List<UserEntity> findByClinic_IdOrderByNameAsc(Long clinicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<UserEntity> findByIdAndClinic_Id(Long id, Long clinicId);
}
