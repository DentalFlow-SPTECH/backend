package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.domain.user.ClinicMembership;
import dental.flow.api.domain.user.Permission;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class ClinicMembershipRepository {
    private final JdbcClient jdbc;

    public ClinicMembershipRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ClinicMembership> memberships(Long userId, String role, Map<Permission, Boolean> overrides) {
        return jdbc.sql("""
                SELECT c.id_clinica, c.nome,
                       CASE WHEN u.id_clinica = c.id_clinica THEN u.id_dentista ELSE v.id_dentista END AS id_dentista,
                       COALESCE(v.proprietario, 0) AS owner
                FROM usuario u JOIN clinica c ON c.id_clinica = u.id_clinica OR c.id_clinica IN
                    (SELECT x.id_clinica FROM usuario_clinica x WHERE x.id_usuario = u.id_usuario)
                LEFT JOIN usuario_clinica v ON v.id_usuario = u.id_usuario AND v.id_clinica = c.id_clinica
                WHERE u.id_usuario = :user
                ORDER BY (c.id_clinica = u.id_clinica) DESC, c.nome, c.id_clinica
                """).param("user", userId).query((rs, index) -> {
                    Long dentist = rs.getObject("id_dentista", Long.class);
                    return new ClinicMembership(rs.getLong("id_clinica"), rs.getString("nome"), dentist, rs.getBoolean("owner"),
                            Permission.effective(role, dentist != null, overrides));
                }).list();
    }

    public void addOwner(Long userId, Long clinicId) {
        jdbc.sql("INSERT INTO usuario_clinica (id_usuario, id_clinica, proprietario) VALUES (:user, :clinic, TRUE)")
                .param("user", userId).param("clinic", clinicId).update();
    }

    public List<Member> candidates(List<Long> managedClinics, Long clinicId, String search, int offset) {
        return jdbc.sql("""
                SELECT u.id_usuario, u.nome, u.login, u.nivel_acesso, u.ativo, u.id_clinica AS home,
                       (u.id_clinica = :clinic OR v.id_usuario IS NOT NULL) AS has_access,
                       IF(u.id_clinica = :clinic, u.id_dentista, v.id_dentista) AS dentist,
                       COALESCE(v.proprietario, FALSE) AS owner
                FROM usuario u LEFT JOIN usuario_clinica v ON v.id_usuario = u.id_usuario AND v.id_clinica = :clinic
                WHERE u.nivel_acesso IN ('DENTISTA', 'RECEPCIONISTA')
                  AND (u.id_clinica IN (:managed) OR v.id_usuario IS NOT NULL)
                  AND (LOCATE(:search, u.nome) > 0 OR LOCATE(:search, u.login) > 0 OR :search = '')
                ORDER BY has_access DESC, u.nome, u.id_usuario LIMIT 21 OFFSET :offset
                """).param("managed", managedClinics).param("clinic", clinicId).param("search", search).param("offset", offset)
                .query((rs, index) -> new Member(rs.getLong("id_usuario"), rs.getString("nome"), rs.getString("login"),
                        rs.getString("nivel_acesso"), rs.getBoolean("ativo"), rs.getLong("home"), rs.getBoolean("has_access"),
                        rs.getObject("dentist", Long.class), rs.getBoolean("owner"))).list();
    }

    public void grant(Long userId, Long clinicId, Long dentistId) {
        boolean existing = jdbc.sql("SELECT EXISTS(SELECT 1 FROM usuario_clinica WHERE id_usuario = :user AND id_clinica = :clinic)")
                .param("user", userId).param("clinic", clinicId).query(Boolean.class).single();
        String statement = existing
                ? "UPDATE usuario_clinica SET id_dentista = :dentist WHERE id_usuario = :user AND id_clinica = :clinic AND proprietario = FALSE"
                : "INSERT INTO usuario_clinica (id_usuario, id_clinica, id_dentista) VALUES (:user, :clinic, :dentist)";
        jdbc.sql(statement).param("user", userId).param("clinic", clinicId).param("dentist", dentistId).update();
    }

    public boolean dentistAlreadyLinked(Long dentistId, Long userId) {
        return jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM usuario WHERE id_dentista = :dentist AND id_usuario <> :user
                    UNION ALL SELECT 1 FROM usuario_clinica WHERE id_dentista = :dentist AND id_usuario <> :user)
                """).param("dentist", dentistId).param("user", userId).query(Boolean.class).single();
    }

    public boolean revoke(Long userId, Long clinicId) {
        return jdbc.sql("DELETE FROM usuario_clinica WHERE id_usuario = :user AND id_clinica = :clinic AND proprietario = FALSE")
                .param("user", userId).param("clinic", clinicId).update() == 1;
    }

    public record Member(Long id, String name, String login, String role, boolean active, Long homeClinicId,
                         boolean member, Long dentistId, boolean owner) {}
}
