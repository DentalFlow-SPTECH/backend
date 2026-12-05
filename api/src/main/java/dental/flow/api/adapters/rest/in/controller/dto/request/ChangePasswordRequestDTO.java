package dental.flow.api.adapters.rest.in.controller.dto.request;

public record ChangePasswordRequestDTO(String currentPassword, String newPassword) {
}
