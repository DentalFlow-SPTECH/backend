package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.application.out.AccountPreferencesRepository;
import dental.flow.api.domain.user.AccountPreferences;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class AccountPreferencesRepositoryImpl implements AccountPreferencesRepository {
    private final JdbcClient jdbc;

    public AccountPreferencesRepositoryImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<AccountPreferences> findByUserId(long userId) {
        return jdbc.sql("""
                        SELECT tamanho_texto, tema, vlibras_ativo
                        FROM preferencia_usuario
                        WHERE id_usuario = :userId
                        """)
                .param("userId", userId)
                .query((row, rowNumber) -> new AccountPreferences(
                        row.getInt("tamanho_texto"),
                        AccountPreferences.Theme.valueOf(row.getString("tema")),
                        row.getBoolean("vlibras_ativo")))
                .optional();
    }

    @Override
    public void save(long userId, AccountPreferences preferences) {
        jdbc.sql("""
                        INSERT INTO preferencia_usuario (id_usuario, tamanho_texto, tema, vlibras_ativo)
                        VALUES (:userId, :textScale, :theme, :vlibrasEnabled) AS novos
                        ON DUPLICATE KEY UPDATE tamanho_texto = novos.tamanho_texto,
                            tema = novos.tema, vlibras_ativo = novos.vlibras_ativo
                        """)
                .param("userId", userId)
                .param("textScale", preferences.textScale())
                .param("theme", preferences.theme().name())
                .param("vlibrasEnabled", preferences.vlibrasEnabled())
                .update();
    }
}
