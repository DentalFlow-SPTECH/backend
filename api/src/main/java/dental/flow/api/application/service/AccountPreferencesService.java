package dental.flow.api.application.service;

import dental.flow.api.application.out.AccountPreferencesRepository;
import dental.flow.api.domain.user.AccountPreferences;
import org.springframework.stereotype.Service;

@Service
public class AccountPreferencesService {
    private final AccountPreferencesRepository repository;

    public AccountPreferencesService(AccountPreferencesRepository repository) {
        this.repository = repository;
    }

    public AccountPreferences find(long userId) {
        return repository.findByUserId(userId).orElse(AccountPreferences.DEFAULT);
    }

    public AccountPreferences update(long userId, AccountPreferences preferences) {
        repository.save(userId, preferences);
        return preferences;
    }
}
