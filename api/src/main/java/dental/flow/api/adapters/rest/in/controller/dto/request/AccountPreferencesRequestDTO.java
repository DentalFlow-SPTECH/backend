package dental.flow.api.adapters.rest.in.controller.dto.request;

import dental.flow.api.domain.user.AccountPreferences;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record AccountPreferencesRequestDTO(
        @NotNull @Min(100) @Max(200) Integer textScale,
        @NotNull AccountPreferences.Theme theme,
        @NotNull Boolean vlibrasEnabled
) {
    public AccountPreferences toDomain() {
        return new AccountPreferences(textScale, theme, vlibrasEnabled);
    }
}
