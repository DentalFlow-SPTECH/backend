package dental.flow.api.adapters.rest.in.controller.dto.response;

import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import dental.flow.api.domain.user.Permission;

import java.util.Arrays;
import java.util.List;

public record UserPermissionsResponseDTO(
        Long id,
        String name,
        String accessLevel,
        List<Permission> defaults,
        List<Permission> permissions,
        List<Option> options
) {
    public record Option(Permission id, boolean available, List<Permission> requires) {}

    public static UserPermissionsResponseDTO from(UserEntity user) {
        boolean linked = user.getDentistId() != null;
        var available = Permission.available(linked);
        var options = Arrays.stream(Permission.values())
                .map(permission -> new Option(permission, available.contains(permission), permission.requires()))
                .toList();
        return new UserPermissionsResponseDTO(user.getId(), user.getName(), user.getAccessLevel(),
                List.copyOf(Permission.defaults(user.getAccessLevel(), linked)),
                List.copyOf(Permission.effective(user.getAccessLevel(), linked, user.getPermissionOverrides())), options);
    }
}
