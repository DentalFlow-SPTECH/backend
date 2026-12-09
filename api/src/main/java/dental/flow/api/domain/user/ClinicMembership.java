package dental.flow.api.domain.user;

import java.util.Set;

public record ClinicMembership(Long id, String name, Long dentistId, boolean owner, Set<Permission> permissions) {}
