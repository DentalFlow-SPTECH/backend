package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.entity.UserEntity;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.domain.user.PasswordPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class AdminAccountProvisioner implements ApplicationRunner {
    private final UserJpaRepository users;
    private final PasswordEncoder encoder;
    private final String login;
    private final String password;

    public AdminAccountProvisioner(UserJpaRepository users, PasswordEncoder encoder,
                                   @Value("${dentalflow.admin.login:}") String login,
                                   @Value("${dentalflow.admin.password:}") String password) {
        this.users = users;
        this.encoder = encoder;
        this.login = login.strip().toLowerCase(Locale.ROOT);
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (login.isEmpty() && password.isEmpty()) {
            return;
        }
        if (!login.matches("[a-z0-9_.-]{3,50}")) {
            throw new IllegalStateException("Defina um login técnico válido para a conta administrativa.");
        }
        var existing = users.findByLogin(login);
        if (existing.isPresent()) {
            if (!"ADMIN".equals(existing.get().getAccessLevel())) {
                throw new IllegalStateException("O login técnico já está associado a uma conta da clínica.");
            }
            return;
        }
        PasswordPolicy.validate(password, login);
        users.saveAndFlush(new UserEntity("Administração do sistema", login, encoder.encode(password), null, null, "ADMIN", true));
    }
}
