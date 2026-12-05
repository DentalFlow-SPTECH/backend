package dental.flow.api.adapters.rest.in.controller.dto.response;

import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;

public record UserSummaryResponseDTO(
        Long id,
        String name,
        String login,
        String accessLevel,
        Long dentistId,
        boolean active
) {
    public static UserSummaryResponseDTO from(UserEntity user) {
        return new UserSummaryResponseDTO(user.getId(), user.getName(), user.getLogin(), user.getAccessLevel(),
                user.getDentistId(), Boolean.TRUE.equals(user.getActive()));
    }
}
