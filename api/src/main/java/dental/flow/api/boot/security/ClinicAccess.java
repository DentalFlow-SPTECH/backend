package dental.flow.api.boot.security;

import dental.flow.api.domain.user.Permission;
import dental.flow.api.domain.user.ClinicMembership;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

public final class ClinicAccess {
    private ClinicAccess() {
    }

    public static DentalFlowUserPrincipal currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof DentalFlowUserPrincipal principal)) {
            throw new AccessDeniedException("Usuário autenticado não identificado.");
        }
        return principal;
    }

    public static Long requireClinic(Long clinicId) {
        DentalFlowUserPrincipal principal = currentUser();
        if (principal.clinicId() == null || clinicId != null && !principal.clinicId().equals(clinicId)) {
            throw new AccessDeniedException("Acesso permitido somente aos dados da própria clínica.");
        }
        return principal.clinicId();
    }

    public static void requirePermission(Permission permission) {
        if (!currentUser().permits(permission)) {
            throw new AccessDeniedException("Acesso não permitido para esta ação.");
        }
    }

    public static List<ClinicMembership> ownedClinics(Permission permission) {
        var user = currentUser();
        var owned = user.clinics().stream().filter(clinic -> clinic.owner() && clinic.permissions().contains(permission)).toList();
        if (!"DENTISTA".equals(user.accessLevel()) || owned.isEmpty()) {
            throw new AccessDeniedException("Visão consolidada disponível para a proprietária.");
        }
        return owned;
    }
}
