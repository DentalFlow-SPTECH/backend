package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import dental.flow.api.adapters.rest.out.persistence.repository.DentistJpaRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.domain.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Acessos da clínica: lista e ativa/desativa usuários. Desativar encerra as sessões na hora. */
@Service
public class UserAccessService {
    private final UserJpaRepository users;
    private final AuthService authService;
    private final SecurityAuditService audit;
    private final DentistJpaRepository dentists;

    public UserAccessService(UserJpaRepository users, AuthService authService, SecurityAuditService audit, DentistJpaRepository dentists) {
        this.users = users;
        this.authService = authService;
        this.audit = audit;
        this.dentists = dentists;
    }

    @Transactional(readOnly = true)
    public List<UserEntity> list(Long clinicId) {
        return users.findByClinic_IdOrderByNameAsc(clinicId);
    }

    public void recordRegistration(DentalFlowUserPrincipal actor, String login) {
        users.findByLogin(login.trim().toLowerCase(Locale.ROOT))
                .filter(user -> actor.clinicId().equals(user.getClinicId()))
                .ifPresent(user -> audit.record("USUARIO_CRIADO", user.getId(), actor.userId(), null));
    }

    @Transactional
    public UserEntity setActive(DentalFlowUserPrincipal actor, Long userId, boolean active) {
        UserEntity user = scopedUser(actor, userId);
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

    @Transactional
    public UserEntity updateProfile(DentalFlowUserPrincipal actor, Long userId, String name, String accessLevel, Long dentistId) {
        UserEntity user = scopedUser(actor, userId);
        User changes = new User(name, user.getLogin(), user.getPassword(), user.getClinicId(), dentistId, accessLevel, user.getActive());
        boolean changedAccess = !user.getAccessLevel().equals(changes.getAccessLevel())
                || !Objects.equals(user.getDentistId(), changes.getDentistId());
        if (changedAccess && actor.userId().equals(userId)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Outro dentista responsável deve alterar o seu perfil de acesso.");
        }
        if (dentistId != null && dentists.findById(dentistId).filter(dentist -> actor.clinicId().equals(dentist.getClinicId())).isEmpty()) {
            throw new NotFoundException(Failures.NOT_FOUND, "Dentista vinculado não encontrado.");
        }
        user.setName(changes.getName());
        user.setAccessLevel(changes.getAccessLevel());
        user.setDentistId(changes.getDentistId());
        users.save(user);
        if (changedAccess) {
            authService.revokeAll(user.getId());
        }
        audit.record("USUARIO_EDITADO", userId, actor.userId(), null);
        return user;
    }

    private UserEntity scopedUser(DentalFlowUserPrincipal actor, Long id) {
        return users.findById(id)
                .filter(found -> actor.clinicId().equals(found.getClinicId()))
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Usuário não encontrado."));
    }
}
