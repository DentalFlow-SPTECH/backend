package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.domain.user.Permission;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {
    private final UserJpaRepository repository;

    public DatabaseUserDetailsService(UserJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return findByLogin(username).orElseThrow(() -> new UsernameNotFoundException("Usuário ou senha inválidos."));
    }

    public Optional<DentalFlowUserPrincipal> findByLogin(String username) {
        if (username == null) {
            return Optional.empty();
        }
        return repository.findByLogin(username.trim().toLowerCase()).map(DatabaseUserDetailsService::toPrincipal);
    }

    public Optional<DentalFlowUserPrincipal> findById(Long userId) {
        return userId == null ? Optional.empty() : repository.findById(userId).map(DatabaseUserDetailsService::toPrincipal);
    }

    static DentalFlowUserPrincipal toPrincipal(UserEntity user) {
        return new DentalFlowUserPrincipal(
                user.getId(),
                user.getClinicId(),
                user.getDentistId(),
                user.getName(),
                user.getLogin(),
                user.getPassword(),
                user.getAccessLevel(),
                Boolean.TRUE.equals(user.getActive()),
                Permission.effective(user.getAccessLevel(), user.getDentistId() != null, user.getPermissionOverrides())
        );
    }
}
