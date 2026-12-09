package dental.flow.api.adapters.rest.in.controller.dto.response;

import dental.flow.api.boot.security.DentalFlowUserPrincipal;
import dental.flow.api.domain.user.ClinicMembership;
import dental.flow.api.domain.user.Permission;

import java.util.List;

public record AuthenticatedUserResponseDTO(
        Long id,
        Long clinicId,
        Long dentistId,
        String name,
        String login,
        String accessLevel,
        List<Permission> permissions,
        List<ClinicMembership> clinics,
        boolean clinicOwner
) {
    public static AuthenticatedUserResponseDTO from(DentalFlowUserPrincipal principal) {
        return new AuthenticatedUserResponseDTO(
                principal.userId(),
                principal.clinicId(),
                principal.dentistId(),
                principal.name(),
                principal.username(),
                principal.accessLevel(),
                principal.permissions().stream().sorted().toList(),
                principal.clinics(),
                principal.clinicOwner()
        );
    }
}
