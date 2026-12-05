package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Acessos da clínica: lista e ativa/desativa usuários. Desativar encerra as sessões na hora. */
@Service
public class UserAccessService {
    private final UserJpaRepository users;
    private final AuthService authService;
    private final SecurityAuditService audit;

    public UserAccessService(UserJpaRepository users, AuthService authService, SecurityAuditService audit) {
        this.users = users;
        this.authService = authService;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<UserEntity> list(Long clinicId) {
        return users.findByClinic_IdOrderByNameAsc(clinicId);
    }

    @Transactional
    public UserEntity setActive(DentalFlowUserPrincipal actor, Long userId, boolean active) {
        UserEntity user = users.findById(userId)
                .filter(found -> actor.clinicId().equals(found.getClinicId()))
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Usuário não encontrado."));
        if (user.getId().equals(actor.userId()) && !active) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Você não pode desativar o seu próprio acesso.");
        }
        if (Boolean.valueOf(active).equals(user.getActive())) {
            return user;
        }
        user.setActive(active);
        users.save(user);
        if (!active) {
            authService.revokeAll(user.getId());
        }
        audit.record(active ? SecurityAuditService.USER_ENABLED : SecurityAuditService.USER_DISABLED, user.getId(), actor.userId(), null);
        return user;
    }
}
