package dental.flow.api.adapters.rest.in.controller.dto.request;

public record UpdateUserRequestDTO(String name, String accessLevel, Long dentistId) {}
