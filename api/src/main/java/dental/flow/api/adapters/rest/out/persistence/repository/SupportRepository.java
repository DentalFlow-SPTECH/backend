package dental.flow.api.adapters.rest.out.persistence.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Pedidos de suporte das clínicas e as mensagens trocadas com a equipe Dental Flow. */
@Repository
public class SupportRepository {
    private static final String SUMMARY = """
            SELECT p.id_pedido, p.assunto, p.situacao, p.criado_em, p.atualizado_em, p.resposta_nao_lida,
                   c.nome, u.nome, u.nivel_acesso
            FROM suporte_pedido p JOIN clinica c ON c.id_clinica = p.id_clinica JOIN usuario u ON u.id_usuario = p.id_usuario
            """;
    private final JdbcClient jdbc;

    public SupportRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long create(long clinicId, long userId, String subject, Context context, LocalDateTime now) {
        var keys = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO suporte_pedido (id_clinica, id_usuario, assunto, situacao, tela, versao, navegador, ultimo_erro, criado_em, atualizado_em)
                VALUES (:clinic, :user, :subject, 'ABERTO', :screen, :version, :browser, :error, :now, :now)
                """).param("clinic", clinicId).param("user", userId).param("subject", subject).param("screen", context.screen())
                .param("version", context.version()).param("browser", context.browser()).param("error", context.lastError())
                .param("now", now).update(keys, "id_pedido");
        return keys.getKey().longValue();
    }

    public void addMessage(long ticketId, long userId, boolean fromTeam, String text, LocalDateTime now) {
        jdbc.sql("""
                INSERT INTO suporte_mensagem (id_pedido, id_usuario, da_equipe, texto, criado_em)
                VALUES (:ticket, :user, :team, :text, :now)
                """).param("ticket", ticketId).param("user", userId).param("team", fromTeam).param("text", text).param("now", now).update();
    }

    public void update(long ticketId, String status, boolean unread, LocalDateTime now) {
        jdbc.sql("UPDATE suporte_pedido SET situacao = :status, resposta_nao_lida = :unread, atualizado_em = :now WHERE id_pedido = :id")
                .param("status", status).param("unread", unread).param("now", now).param("id", ticketId).update();
    }

    public void markRead(long ticketId) {
        jdbc.sql("UPDATE suporte_pedido SET resposta_nao_lida = FALSE WHERE id_pedido = :id").param("id", ticketId).update();
    }

    public List<Summary> mine(long userId, long clinicId) {
        return jdbc.sql(SUMMARY + " WHERE p.id_usuario = :user AND p.id_clinica = :clinic ORDER BY p.atualizado_em DESC, p.id_pedido DESC LIMIT 30")
                .param("user", userId).param("clinic", clinicId).query(SupportRepository::summary).list();
    }

    public List<Summary> queue(String status) {
        return jdbc.sql(SUMMARY + " WHERE p.situacao = :status ORDER BY p.atualizado_em DESC, p.id_pedido DESC LIMIT 100")
                .param("status", status).query(SupportRepository::summary).list();
    }

    public Map<String, Long> counts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        jdbc.sql("SELECT situacao, COUNT(*) FROM suporte_pedido GROUP BY situacao")
                .query((rs, index) -> counts.put(rs.getString(1), rs.getLong(2))).list();
        return counts;
    }

    public Optional<Ticket> find(long ticketId) {
        return jdbc.sql("""
                SELECT p.id_pedido, p.id_clinica, p.id_usuario, p.assunto, p.situacao, p.criado_em, p.atualizado_em, p.resposta_nao_lida,
                       c.nome, u.nome, u.nivel_acesso, p.tela, p.versao, p.navegador, p.ultimo_erro
                FROM suporte_pedido p JOIN clinica c ON c.id_clinica = p.id_clinica JOIN usuario u ON u.id_usuario = p.id_usuario
                WHERE p.id_pedido = :id
                """).param("id", ticketId).query((rs, index) -> new Ticket(rs.getLong(1), rs.getLong(2), rs.getLong(3),
                        new Summary(rs.getLong(1), rs.getString(4), rs.getString(5), rs.getObject(6, LocalDateTime.class),
                                rs.getObject(7, LocalDateTime.class), rs.getBoolean(8), rs.getString(9), rs.getString(10), rs.getString(11)),
                        new Context(rs.getString(12), rs.getString(13), rs.getString(14), rs.getString(15)))).optional();
    }

    public List<Message> messages(long ticketId) {
        return jdbc.sql("""
                SELECT m.id_mensagem, m.da_equipe, u.nome, m.texto, m.criado_em
                FROM suporte_mensagem m JOIN usuario u ON u.id_usuario = m.id_usuario
                WHERE m.id_pedido = :id ORDER BY m.criado_em, m.id_mensagem
                """).param("id", ticketId).query((rs, index) -> new Message(rs.getLong(1), rs.getBoolean(2),
                        rs.getBoolean(2) ? "Equipe Dental Flow" : rs.getString(3), rs.getString(4), rs.getObject(5, LocalDateTime.class))).list();
    }

    private static Summary summary(java.sql.ResultSet rs, int index) throws java.sql.SQLException {
        return new Summary(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDateTime.class),
                rs.getObject(5, LocalDateTime.class), rs.getBoolean(6), rs.getString(7), rs.getString(8), rs.getString(9));
    }

    public record Context(String screen, String version, String browser, String lastError) {}
    public record Summary(long id, String subject, String status, LocalDateTime createdAt, LocalDateTime updatedAt, boolean unread,
                          String clinicName, String requesterName, String requesterAccess) {}
    public record Ticket(long id, long clinicId, long userId, Summary summary, Context context) {}
    public record Message(long id, boolean fromTeam, String author, String text, LocalDateTime createdAt) {}
}
