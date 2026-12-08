package dental.flow.api.application.out;

import dental.flow.api.domain.user.AccountPreferences;

import java.util.Optional;

public interface AccountPreferencesRepository {
    Optional<AccountPreferences> findByUserId(long userId);

    void save(long userId, AccountPreferences preferences);
}
