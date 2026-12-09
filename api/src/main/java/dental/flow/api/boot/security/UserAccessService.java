package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import dental.flow.api.adapters.rest.out.persistence.repository.DentistJpaRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.domain.user.Permission;
import dental.flow.api.domain.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Administração das contas e permissões individuais da própria clínica. */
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
        return users.findByClinic_IdOrderByNameAsc(clinicId).stream().filter(UserAccessService::isClinicUser).toList();
    }

    public void recordRegistration(DentalFlowUserPrincipal actor, String login) {
        users.findByLogin(login.trim().toLowerCase(Locale.ROOT))
                .filter(user -> actor.clinicId().equals(user.getClinicId()))
                .ifPresent(user -> audit.record("USUARIO_CRIADO", user.getId(), actor.userId(), null));
    }

    @Transactional(readOnly = true)
    public UserEntity permissions(DentalFlowUserPrincipal actor, Long id) {
        return scopedUser(actor, id);
    }

    @Transactional
    public UserEntity updatePermissions(DentalFlowUserPrincipal actor, Long id, List<Permission> requested) {
        UserEntity user = lockScopedUser(actor, id);
        if (actor.userId().equals(id)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Outro dentista responsável deve alterar suas permissões.");
        }
        protectOwner(id);
        if (requested == null || requested.stream().anyMatch(Objects::isNull)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Informe as permissões da conta.");
        }
        var selected = requested.isEmpty() ? EnumSet.noneOf(Permission.class) : EnumSet.copyOf(requested);
        boolean linked = user.getDentistId() != null;
        if (!Permission.available(linked).containsAll(selected)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "As permissões do Mapa do dia exigem uma conta vinculada a um dentista.");
        }
        if (selected.stream().anyMatch(permission -> !permission.satisfiesRequirements(selected))) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Libere as permissões de consulta necessárias para as ações escolhidas.");
        }

        var defaults = Permission.defaults(user.getAccessLevel(), linked);
        var overrides = new EnumMap<Permission, Boolean>(Permission.class);
        for (var permission : Permission.available(linked)) {
            if (defaults.contains(permission) != selected.contains(permission)) {
                overrides.put(permission, selected.contains(permission));
            }
        }

        if (!overrides.equals(user.getPermissionOverrides())) {
            user.replacePermissionOverrides(overrides);
            authService.revokeAll(user.getId());
            audit.record("PERMISSOES_ALTERADAS", user.getId(), actor.userId(), null);
        }
        return user;
    }

    @Transactional
    public UserEntity setActive(DentalFlowUserPrincipal actor, Long userId, boolean active) {
        UserEntity user = lockScopedUser(actor, userId);
        if (user.getId().equals(actor.userId()) && !active) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Você não pode desativar o seu próprio acesso.");
        }
        if (!active) {
            protectOwner(userId);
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
        UserEntity user = lockScopedUser(actor, userId);
        User changes = new User(name, user.getLogin(), user.getPassword(), user.getClinicId(), dentistId, accessLevel, user.getActive());
        boolean changedAccess = !user.getAccessLevel().equals(changes.getAccessLevel())
                || !Objects.equals(user.getDentistId(), changes.getDentistId());
        if (changedAccess && actor.userId().equals(userId)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Outro dentista responsável deve alterar o seu perfil de acesso.");
        }
        if (changedAccess) {
            protectOwner(userId);
        }
        if (dentistId != null && dentists.findById(dentistId).filter(dentist -> actor.clinicId().equals(dentist.getClinicId())).isEmpty()) {
            throw new NotFoundException(Failures.NOT_FOUND, "Dentista vinculado não encontrado.");
        }
        if (dentistId != null && users.otherDentistGrants(dentistId, userId) > 0) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Este dentista já está vinculado a outra conta.");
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
                .filter(found -> actor.clinicId().equals(found.getClinicId()) && isClinicUser(found))
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Usuário não encontrado."));
    }

    private UserEntity lockScopedUser(DentalFlowUserPrincipal actor, Long id) {
        return users.findByIdAndClinic_Id(id, actor.clinicId())
                .filter(UserAccessService::isClinicUser)
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Usuário não encontrado."));
    }

    private void protectOwner(Long id) {
        if (users.ownedClinicCount(id) > 0) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "O acesso da proprietária não pode ser alterado por outro dentista.");
        }
    }

    private static boolean isClinicUser(UserEntity user) {
        return !"ADMIN".equals(user.getAccessLevel());
    }
}
