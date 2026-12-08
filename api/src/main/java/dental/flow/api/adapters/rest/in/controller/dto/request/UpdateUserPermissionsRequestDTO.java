package dental.flow.api.adapters.rest.in.controller.dto.request;

import dental.flow.api.domain.user.Permission;

import java.util.List;

public record UpdateUserPermissionsRequestDTO(List<Permission> permissions) {}
