package dental.flow.api.boot.security;

import dental.flow.api.domain.user.ClinicMembership;
import dental.flow.api.domain.user.Permission;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

public record DentalFlowUserPrincipal(
        Long userId,
        Long clinicId,
        Long dentistId,
        String name,
        String username,
        String password,
        String accessLevel,
        boolean enabled,
        Set<Permission> permissions,
        List<ClinicMembership> clinics
) implements UserDetails {
    public DentalFlowUserPrincipal {
        permissions = Set.copyOf(permissions);
        clinics = List.copyOf(clinics);
    }

    public DentalFlowUserPrincipal(Long userId, Long clinicId, Long dentistId, String name, String username,
                                   String password, String accessLevel, boolean enabled, Set<Permission> permissions) {
        this(userId, clinicId, dentistId, name, username, password, accessLevel, enabled, permissions, List.of());
    }

    public DentalFlowUserPrincipal(Long userId, Long clinicId, Long dentistId, String name, String username,
                                   String password, String accessLevel, boolean enabled) {
        this(userId, clinicId, dentistId, name, username, password, accessLevel, enabled,
                Permission.defaults(accessLevel, dentistId != null));
    }

    public boolean permits(Permission permission) {
        return permissions.contains(permission);
    }

    public boolean clinicOwner() {
        return clinics.stream().anyMatch(clinic -> clinic.id().equals(clinicId) && clinic.owner());
    }

    public Optional<DentalFlowUserPrincipal> forClinic(Long requested) {
        if (requested.equals(clinicId) && !"ADMIN".equals(accessLevel)) {
            return Optional.of(this);
        }
        return clinics.stream().filter(clinic -> clinic.id().equals(requested)).findFirst()
                .map(clinic -> new DentalFlowUserPrincipal(userId, clinic.id(), clinic.dentistId(), name, username, password,
                        accessLevel, enabled, clinic.permissions(), clinics));
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return Stream.concat(Stream.of("ROLE_" + accessLevel), permissions.stream().map(Permission::name))
                .map(SimpleGrantedAuthority::new).toList();
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
