package dental.flow.api.adapters.rest.out.persistence.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public class SystemOperationsRepository {
    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    public SystemOperationsRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    public long databaseBytes() {
        return jdbc.sql("""
                SELECT COALESCE(SUM(data_length + index_length), 0) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'
                """).query(Long.class).single();
    }

    public void recordRequests(List<RequestSample> samples) {
        batch.batchUpdate("INSERT INTO sistema_requisicao (momento, rota, codigo, duracao_ms) VALUES (?, ?, ?, ?)", samples, 500,
                (statement, sample) -> {
                    statement.setObject(1, sample.when());
                    statement.setString(2, sample.route());
                    statement.setInt(3, sample.status());
                    statement.setInt(4, sample.duration());
                });
    }

    public void trim(LocalDateTime before) {
        jdbc.sql("DELETE FROM sistema_requisicao WHERE momento < :before").param("before", before).update();
    }

    public List<Metric> metrics(LocalDateTime start, Bucket bucket) {
        String group = switch (bucket) {
            case ROUTE -> "rota";
            case HOUR -> "DATE_FORMAT(momento, '%Y-%m-%dT%H:00')";
            case DAY -> "DATE_FORMAT(momento, '%Y-%m-%d')";
            case TOTAL -> "'TOTAL'";
        };
        return jdbc.sql("""
                WITH samples AS (SELECT %s bucket, id, codigo, duracao_ms FROM sistema_requisicao WHERE momento >= :start),
                ranked AS (SELECT *, ROW_NUMBER() OVER (PARTITION BY bucket ORDER BY duracao_ms, id) position_in_group,
                    COUNT(*) OVER (PARTITION BY bucket) sample_count FROM samples)
                SELECT bucket, COUNT(*), SUM(codigo >= 400), ROUND(AVG(duracao_ms)),
                       MAX(CASE WHEN position_in_group = CEIL(sample_count * 0.95) THEN duracao_ms END)
                FROM ranked GROUP BY bucket ORDER BY bucket
                """.formatted(group)).param("start", start).query((rs, index) -> new Metric(rs.getString(1), rs.getLong(2),
                        rs.getLong(3), rs.getLong(4), rs.getLong(5))).list();
    }

    public List<RecentError> errors(LocalDateTime start) {
        return jdbc.sql("""
                SELECT momento, rota, codigo FROM sistema_requisicao WHERE momento >= :start AND codigo >= 400
                ORDER BY momento DESC, id DESC LIMIT 20
                """).param("start", start).query((rs, index) -> new RecentError(rs.getObject(1, LocalDateTime.class), rs.getString(2),
                        rs.getInt(3), errorMessage(rs.getInt(3)))).list();
    }

    public List<AuditRow> audit(Long actor, LocalDateTime start, LocalDateTime end, int offset) {
        return jdbc.sql("""
                SELECT a.id_auditoria, a.data_hora, u.nome, u.login, a.tabela, a.acao, a.id_registro
                FROM auditoria a JOIN usuario u ON u.id_usuario = a.id_usuario
                WHERE a.data_hora >= :start AND a.data_hora < :end AND (:actor IS NULL OR a.id_usuario = :actor)
                ORDER BY a.data_hora DESC, a.id_auditoria DESC LIMIT 21 OFFSET :offset
                """).param("actor", actor).param("start", start).param("end", end).param("offset", offset)
                .query((rs, index) -> new AuditRow(rs.getLong(1), rs.getObject(2, LocalDateTime.class), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getLong(7))).list();
    }

    public List<Person> people(String search) {
        return jdbc.sql("""
                SELECT id_usuario, nome, login FROM usuario WHERE LOCATE(:search, nome) > 0 OR LOCATE(:search, login) > 0
                ORDER BY nome, id_usuario LIMIT 20
                """).param("search", search).query((rs, index) -> new Person(rs.getLong(1), rs.getString(2), rs.getString(3))).list();
    }

    public List<SessionRow> sessions(LocalDateTime now, int offset) {
        return jdbc.sql("""
                SELECT u.id_usuario, u.nome, u.login, COUNT(*), MAX(t.criado_em), MAX(t.expira_em)
                FROM refresh_token t JOIN usuario u ON u.id_usuario = t.id_usuario
                WHERE t.revogado_em IS NULL AND t.expira_em > :now AND u.ativo = TRUE
                GROUP BY u.id_usuario, u.nome, u.login ORDER BY u.nome, u.id_usuario LIMIT 21 OFFSET :offset
                """).param("now", now).param("offset", offset).query((rs, index) -> new SessionRow(rs.getLong(1), rs.getString(2),
                        rs.getString(3), rs.getLong(4), rs.getObject(5, LocalDateTime.class), rs.getObject(6, LocalDateTime.class))).list();
    }

    private static String errorMessage(int status) {
        return switch (status) {
            case 400 -> "Dados da solicitação inválidos";
            case 401 -> "Autenticação exigida ou sessão encerrada";
            case 403 -> "Acesso recusado";
            case 404 -> "Registro não encontrado";
            case 409 -> "Conflito ao gravar";
            case 422 -> "Regras de preenchimento não atendidas";
            case 429 -> "Muitas tentativas";
            case 503 -> "Serviço indisponível";
            default -> status >= 500 ? "Falha no processamento" : "Solicitação recusada";
        };
    }

    public enum Bucket { ROUTE, HOUR, DAY, TOTAL }
    public record RequestSample(LocalDateTime when, String route, int status, int duration) {}
    public record Metric(String label, long requests, long errors, long averageMs, long p95Ms) {}
    public record RecentError(LocalDateTime when, String route, int status, String message) {}
    public record AuditRow(long id, LocalDateTime when, String person, String login, String table, String action, long recordId) {}
    public record Person(long id, String name, String login) {}
    public record SessionRow(long userId, String name, String login, long count, LocalDateTime renewedAt, LocalDateTime expiresAt) {}
}
