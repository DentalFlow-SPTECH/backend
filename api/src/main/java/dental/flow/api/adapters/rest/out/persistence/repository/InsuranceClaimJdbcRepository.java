package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.application.out.InsuranceClaimRepository;
import dental.flow.api.domain.insurance.InsuranceClaim;
import dental.flow.api.domain.insurance.InsuranceClaim.Status;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class InsuranceClaimJdbcRepository implements InsuranceClaimRepository {
    private static final String VISIT_COLUMNS = """
            a.id_atendimento, m.id_mapa_diario, m.id_dentista, d.nome AS dentista,
            p.nome AS procedimento_catalogo, m.data_mapa, COALESCE(a.hora_entrada, a.hora_agendada) AS hora,
            a.numero_linha, a.valor AS valor_mapa
            """;
    private static final String VISIT_RELATIONS = """
            FROM atendimento a
            JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
            JOIN dentista d ON d.id_dentista = m.id_dentista
            LEFT JOIN procedimento p ON p.id_procedimento = a.id_procedimento AND p.id_clinica = m.id_clinica
            """;
    private static final String CLAIM_RELATIONS = VISIT_RELATIONS
            + " JOIN cobranca_convenio c ON c.id_atendimento = a.id_atendimento ";
    private static final String PERIOD = """
            AND m.data_mapa >= :start AND m.data_mapa < :end
            AND (:dentist IS NULL OR m.id_dentista = :dentist)
            """;
    private static final String ELIGIBLE = " WHERE m.id_clinica = :clinic AND m.status = 'FECHADO' AND a.codigo_pagamento = 'CONVENIO' ";
    private static final String CLAIM_SELECT = "SELECT c.*, " + VISIT_COLUMNS + CLAIM_RELATIONS + " WHERE m.id_clinica = :clinic ";

    private static final RowMapper<Visit> VISIT = (rs, row) -> {
        var time = rs.getTime("hora");
        return new Visit(rs.getLong("id_atendimento"), rs.getLong("id_mapa_diario"), rs.getLong("id_dentista"),
                rs.getString("dentista"), rs.getString("procedimento_catalogo"), rs.getObject("data_mapa", LocalDate.class),
                time == null ? null : time.toLocalTime(), rs.getInt("numero_linha"), rs.getBigDecimal("valor_mapa"));
    };
    private static final RowMapper<Item> ITEM = (rs, row) -> {
        var details = new InsuranceClaim.Details(rs.getString("procedimento"), rs.getString("operadora"),
                rs.getString("guia"), rs.getBigDecimal("valor_cobranca"), rs.getObject("prazo", LocalDate.class),
                rs.getString("comprovantes_pendentes"));
        return new Item(new InsuranceClaim(rs.getLong("id_cobranca"), rs.getLong("id_atendimento"), details,
                Status.valueOf(rs.getString("situacao")), rs.getBigDecimal("valor_glosado"),
                rs.getBigDecimal("valor_recuperado"), rs.getString("motivo_glosa"), rs.getLong("versao")), VISIT.mapRow(rs, row));
    };

    private final NamedParameterJdbcTemplate jdbc;

    public InsuranceClaimJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Visit> eligible(long clinicId, YearMonth month, Long dentistId, Long mapId) {
        return jdbc.query("SELECT " + VISIT_COLUMNS + VISIT_RELATIONS + ELIGIBLE + PERIOD + """
                AND (:map IS NULL OR m.id_mapa_diario = :map)
                AND NOT EXISTS (SELECT 1 FROM cobranca_convenio c WHERE c.id_atendimento = a.id_atendimento)
                ORDER BY m.data_mapa DESC, a.numero_linha, a.id_atendimento
                """, period(clinicId, month, dentistId).addValue("map", mapId, Types.BIGINT), VISIT);
    }

    @Override
    public Optional<Visit> findEligibleForUpdate(long clinicId, long visitId) {
        return jdbc.query("SELECT " + VISIT_COLUMNS + VISIT_RELATIONS + ELIGIBLE + " AND a.id_atendimento = :visit FOR UPDATE",
                Map.of("clinic", clinicId, "visit", visitId), VISIT).stream().findFirst();
    }

    @Override
    public Optional<Item> find(long clinicId, long id) {
        return jdbc.query(CLAIM_SELECT + " AND c.id_cobranca = :id", Map.of("clinic", clinicId, "id", id), ITEM).stream().findFirst();
    }

    @Override
    public List<Item> list(long clinicId, YearMonth month, Long dentistId) {
        return jdbc.query(CLAIM_SELECT + PERIOD
                + " ORDER BY m.data_mapa DESC, c.id_cobranca DESC", period(clinicId, month, dentistId), ITEM);
    }

    @Override
    public List<Item> priorities(long clinicId, YearMonth month, Long dentistId) {
        return jdbc.query(CLAIM_SELECT + PERIOD + """
                AND c.situacao IN ('AGUARDANDO_COMPROVANTES', 'PRONTA_ENVIO', 'GLOSA_ABERTA', 'EM_RECURSO')
                ORDER BY c.prazo IS NULL, c.prazo, m.data_mapa, c.id_cobranca
                LIMIT 3
                """, period(clinicId, month, dentistId), ITEM);
    }

    @Override
    public Totals totals(long clinicId, YearMonth month, Long dentistId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN c.situacao = 'AGUARDANDO_COMPROVANTES' THEN c.valor_cobranca END), 0) AS doc_value,
                    COUNT(CASE WHEN c.situacao = 'AGUARDANDO_COMPROVANTES' THEN 1 END) AS doc_count,
                    COUNT(CASE WHEN c.situacao = 'AGUARDANDO_COMPROVANTES' AND c.valor_cobranca IS NULL THEN 1 END) AS doc_unknown,
                    COALESCE(SUM(CASE WHEN c.situacao IN ('GLOSA_ABERTA', 'EM_RECURSO') THEN c.valor_glosado - c.valor_recuperado END), 0) AS open_value,
                    COUNT(CASE WHEN c.situacao IN ('GLOSA_ABERTA', 'EM_RECURSO') THEN 1 END) AS open_count,
                    COALESCE(SUM(CASE WHEN c.situacao = 'ENCERRADA' THEN c.valor_glosado - c.valor_recuperado END), 0) AS loss_value,
                    COUNT(CASE WHEN c.situacao = 'ENCERRADA' THEN 1 END) AS loss_count
                """ + CLAIM_RELATIONS + " WHERE m.id_clinica = :clinic " + PERIOD, period(clinicId, month, dentistId),
                (rs, row) -> new Totals(new Metric(rs.getBigDecimal("doc_value"), rs.getLong("doc_count")),
                        new Metric(rs.getBigDecimal("open_value"), rs.getLong("open_count")),
                        new Metric(rs.getBigDecimal("loss_value"), rs.getLong("loss_count")), rs.getLong("doc_unknown")));
    }

    @Override
    public long insert(InsuranceClaim claim) {
        var key = new GeneratedKeyHolder();
        jdbc.update("""
                INSERT INTO cobranca_convenio
                    (id_atendimento, procedimento, operadora, guia, prazo, comprovantes_pendentes, valor_cobranca, situacao)
                VALUES (:visit, :procedure, :operator, :guide, :deadline, :documents, :amount, :status)
                """, values(claim).addValue("visit", claim.visitId()), key, new String[]{"id_cobranca"});
        return key.getKey().longValue();
    }

    @Override
    public boolean update(InsuranceClaim claim) {
        return jdbc.update("""
                UPDATE cobranca_convenio
                SET procedimento = :procedure, operadora = :operator, guia = :guide, prazo = :deadline,
                    comprovantes_pendentes = :documents, valor_cobranca = :amount, situacao = :status,
                    valor_glosado = :denied, valor_recuperado = :recovered, motivo_glosa = :reason, versao = :version
                WHERE id_cobranca = :id AND versao = :previous
                """, values(claim).addValue("id", claim.id()).addValue("denied", claim.denied())
                .addValue("recovered", claim.recovered()).addValue("reason", claim.denialReason())
                .addValue("version", claim.version()).addValue("previous", claim.version() - 1)) == 1;
    }

    @Override
    public void addEvent(long id, long actorId, Event event) {
        jdbc.update("""
                INSERT INTO cobranca_convenio_evento
                    (id_cobranca, id_usuario, acao, data_evento, registrado_em, valor, observacao)
                VALUES (:id, :actor, :action, :date, :recorded, :amount, :note)
                """, new MapSqlParameterSource().addValue("id", id).addValue("actor", actorId)
                .addValue("action", event.action()).addValue("date", event.date()).addValue("recorded", event.recordedAt())
                .addValue("amount", event.amount()).addValue("note", event.note()));
    }

    @Override
    public List<Event> history(long id) {
        return jdbc.query("""
                SELECT e.acao, e.data_evento, e.registrado_em, u.nome, e.valor, e.observacao
                FROM cobranca_convenio_evento e
                JOIN usuario u ON u.id_usuario = e.id_usuario
                WHERE e.id_cobranca = :id ORDER BY e.id_evento DESC
                """, Map.of("id", id), (rs, row) -> new Event(rs.getString("acao"), rs.getObject("data_evento", LocalDate.class),
                rs.getTimestamp("registrado_em").toLocalDateTime(), rs.getString("nome"), rs.getBigDecimal("valor"), rs.getString("observacao")));
    }

    private static MapSqlParameterSource period(long clinicId, YearMonth month, Long dentistId) {
        return new MapSqlParameterSource().addValue("clinic", clinicId).addValue("start", month.atDay(1))
                .addValue("end", month.plusMonths(1).atDay(1)).addValue("dentist", dentistId, Types.BIGINT);
    }

    private static MapSqlParameterSource values(InsuranceClaim claim) {
        var details = claim.details();
        return new MapSqlParameterSource().addValue("procedure", details.procedure()).addValue("operator", details.operator())
                .addValue("guide", details.guide()).addValue("deadline", details.deadline()).addValue("documents", details.missingDocuments())
                .addValue("amount", details.amount()).addValue("status", claim.status().name());
    }
}
