package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.application.out.ClinicOverviewRepository;
import dental.flow.api.boot.exception.DatabaseException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.domain.dashboard.ClinicOverviewData.AppointmentsWithoutOutcome;
import dental.flow.api.domain.dashboard.ClinicOverviewData.DentistRow;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Lost;
import dental.flow.api.domain.dashboard.ClinicOverviewData.LowStock;
import dental.flow.api.domain.dashboard.ClinicOverviewData.MonthPoint;
import dental.flow.api.domain.dashboard.ClinicOverviewData.MonthTotals;
import dental.flow.api.domain.dashboard.ClinicOverviewData.OpenMaps;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Patients;
import dental.flow.api.domain.dashboard.ClinicOverviewData.PaymentRow;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Pending;
import dental.flow.api.domain.dashboard.ClinicOverviewData.ProcedureRow;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Recall;
import dental.flow.api.domain.dashboard.ClinicOverviewData.RecallPatient;
import dental.flow.api.domain.dashboard.ClinicOverviewData.UncheckedVouchers;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Consultas do painel do dono em SQL (MySQL), cobertas pelo teste de integração com MySQL real.
 * O dentista de um atendimento é o da linha; sem ele, o do mapa do dia.
 */
@Repository
public class ClinicOverviewRepositoryImpl implements ClinicOverviewRepository {
    private static final String MAP_FILTER = " m.id_clinica = :clinicId AND (:dentistId IS NULL OR m.id_dentista = :dentistId) ";
    private static final String VISIT_DENTIST = " COALESCE(a.id_dentista, m.id_dentista) ";
    private static final String VISIT_FILTER = " m.id_clinica = :clinicId AND (:dentistId IS NULL OR" + VISIT_DENTIST + "= :dentistId)"
            + " AND m.data_mapa >= :start AND m.data_mapa < :end ";
    private static final String APPOINTMENT_FILTER = " ag.id_clinica = :clinicId AND (:dentistId IS NULL OR ag.id_dentista = :dentistId) ";
    private static final int MAX_LISTED = 5;

    private final NamedParameterJdbcTemplate jdbc;

    public ClinicOverviewRepositoryImpl(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public MonthTotals monthTotals(Long clinicId, Long dentistId, LocalDate start, LocalDate end) {
        return read(() -> jdbc.queryForObject("""
                SELECT COALESCE(SUM(m.bruto_geral), 0) gross, COALESCE(SUM(m.saldo_final), 0) balance,
                       COALESCE(SUM(m.desconto_cartoes), 0) card_fees, COUNT(DISTINCT m.data_mapa) days, MAX(m.data_mapa) last_map
                FROM mapa_diario m
                WHERE""" + MAP_FILTER + "AND m.data_mapa >= :start AND m.data_mapa < :end",
                params(clinicId, dentistId, start, end),
                (rs, row) -> new MonthTotals(rs.getBigDecimal("gross"), rs.getBigDecimal("balance"), rs.getBigDecimal("card_fees"),
                        rs.getLong("days"), date(rs, "last_map"))));
    }

    @Override
    public BigDecimal materialCost(Long clinicId, LocalDate start, LocalDate end) {
        return read(() -> jdbc.queryForObject("""
                SELECT COALESCE(SUM(mi.quantidade * mi.custo_unitario_na_data), 0)
                FROM movimentacao_insumo mi JOIN insumo i ON i.id_insumo = mi.id_insumo
                WHERE i.id_clinica = :clinicId AND mi.tipo = 'SAIDA'
                  AND mi.data_movimentacao >= :start AND mi.data_movimentacao < :end""",
                params(clinicId, null, start, end), BigDecimal.class));
    }

    @Override
    public List<MonthPoint> trend(Long clinicId, Long dentistId, YearMonth first, YearMonth last) {
        MapSqlParameterSource params = params(clinicId, dentistId, first.atDay(1), last.plusMonths(1).atDay(1));
        return read(() -> {
            Map<YearMonth, BigDecimal[]> maps = new HashMap<>();
            Map<YearMonth, Long> days = new HashMap<>();
            jdbc.query("""
                    SELECT YEAR(m.data_mapa) y, MONTH(m.data_mapa) mo, SUM(m.bruto_geral) gross, SUM(m.saldo_final) balance,
                           COUNT(DISTINCT m.data_mapa) days
                    FROM mapa_diario m
                    WHERE""" + MAP_FILTER + "AND m.data_mapa >= :start AND m.data_mapa < :end GROUP BY YEAR(m.data_mapa), MONTH(m.data_mapa)",
                    params, rs -> {
                        YearMonth month = YearMonth.of(rs.getInt("y"), rs.getInt("mo"));
                        maps.put(month, new BigDecimal[]{rs.getBigDecimal("gross"), rs.getBigDecimal("balance")});
                        days.put(month, rs.getLong("days"));
                    });
            Map<YearMonth, BigDecimal> material = new HashMap<>();
            jdbc.query("""
                    SELECT YEAR(mi.data_movimentacao) y, MONTH(mi.data_movimentacao) mo, SUM(mi.quantidade * mi.custo_unitario_na_data) cost
                    FROM movimentacao_insumo mi JOIN insumo i ON i.id_insumo = mi.id_insumo
                    WHERE i.id_clinica = :clinicId AND mi.tipo = 'SAIDA' AND mi.data_movimentacao >= :start AND mi.data_movimentacao < :end
                    GROUP BY YEAR(mi.data_movimentacao), MONTH(mi.data_movimentacao)""",
                    params, rs -> {
                        material.put(YearMonth.of(rs.getInt("y"), rs.getInt("mo")), rs.getBigDecimal("cost"));
                    });
            List<MonthPoint> points = new ArrayList<>();
            for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
                BigDecimal[] values = maps.get(month);
                points.add(new MonthPoint(month.getYear(), month.getMonthValue(),
                        values == null ? null : values[0], values == null ? null : values[1],
                        material.getOrDefault(month, BigDecimal.ZERO), days.getOrDefault(month, 0L)));
            }
            return points;
        });
    }

    @Override
    public Lost lost(Long clinicId, Long dentistId, LocalDate start, LocalDate end) {
        return read(() -> jdbc.queryForObject("""
                SELECT COALESCE(SUM(ag.status = 'FALTOU'), 0) no_shows, COALESCE(SUM(ag.status = 'CANCELADO'), 0) cancellations,
                       COALESCE(SUM(p.valor), 0) lost_value
                FROM agendamento ag JOIN procedimento p ON p.id_procedimento = ag.id_procedimento
                WHERE""" + APPOINTMENT_FILTER + "AND ag.status IN ('FALTOU', 'CANCELADO') AND ag.data_hora >= :start AND ag.data_hora < :end",
                params(clinicId, dentistId, start, end),
                (rs, row) -> new Lost(rs.getLong("no_shows"), rs.getLong("cancellations"), rs.getBigDecimal("lost_value"))));
    }

    @Override
    public Patients patients(Long clinicId, Long dentistId, LocalDate start, LocalDate end) {
        MapSqlParameterSource params = params(clinicId, dentistId, start, end);
        return read(() -> {
            Long attended = jdbc.queryForObject("""
                    SELECT COUNT(DISTINCT a.id_paciente)
                    FROM atendimento a JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
                    WHERE a.id_paciente IS NOT NULL AND""" + VISIT_FILTER, params, Long.class);
            // Novo: o primeiro atendimento do paciente na clínica caiu neste mês (e, com filtro, foi com este dentista no mês).
            Long newPatients = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM (
                        SELECT a.id_paciente
                        FROM atendimento a JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
                        WHERE m.id_clinica = :clinicId AND a.id_paciente IS NOT NULL
                        GROUP BY a.id_paciente
                        HAVING MIN(m.data_mapa) >= :start AND MIN(m.data_mapa) < :end
                           AND SUM(m.data_mapa >= :start AND m.data_mapa < :end
                                   AND (:dentistId IS NULL OR""" + VISIT_DENTIST + "= :dentistId)) > 0) first_visits",
                    params, Long.class);
            return new Patients(value(attended), value(newPatients));
        });
    }

    @Override
    public List<DentistRow> dentists(Long clinicId, Long dentistId, LocalDate start, LocalDate end) {
        MapSqlParameterSource params = params(clinicId, dentistId, start, end);
        return read(() -> {
            Map<Long, Long> noShows = new HashMap<>();
            jdbc.query("""
                    SELECT ag.id_dentista, COUNT(*) total FROM agendamento ag
                    WHERE""" + APPOINTMENT_FILTER + "AND ag.status = 'FALTOU' AND ag.data_hora >= :start AND ag.data_hora < :end GROUP BY ag.id_dentista",
                    params, rs -> {
                        noShows.put(rs.getLong("id_dentista"), rs.getLong("total"));
                    });
            return jdbc.query("""
                    SELECT d.id_dentista, d.nome, COALESCE(SUM(a.valor), 0) gross, COUNT(*) visits
                    FROM atendimento a JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
                    JOIN dentista d ON d.id_dentista =""" + VISIT_DENTIST + """
                    WHERE""" + VISIT_FILTER + "GROUP BY d.id_dentista, d.nome ORDER BY gross DESC, d.nome",
                    params, (rs, row) -> new DentistRow(rs.getLong("id_dentista"), rs.getString("nome"), rs.getBigDecimal("gross"),
                            rs.getLong("visits"), noShows.getOrDefault(rs.getLong("id_dentista"), 0L)));
        });
    }

    @Override
    public List<ProcedureRow> procedures(Long clinicId, Long dentistId, LocalDate start, LocalDate end) {
        return read(() -> jdbc.query("""
                SELECT p.id_procedimento, COALESCE(p.nome, 'Sem procedimento') nome, COUNT(*) total, COALESCE(SUM(a.valor), 0) gross
                FROM atendimento a JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
                LEFT JOIN procedimento p ON p.id_procedimento = a.id_procedimento
                WHERE""" + VISIT_FILTER + "GROUP BY p.id_procedimento, p.nome ORDER BY gross DESC, nome",
                params(clinicId, dentistId, start, end),
                (rs, row) -> new ProcedureRow(nullableLong(rs, "id_procedimento"), rs.getString("nome"), rs.getLong("total"), rs.getBigDecimal("gross"))));
    }

    @Override
    public List<PaymentRow> payments(Long clinicId, Long dentistId, LocalDate start, LocalDate end) {
        return read(() -> jdbc.query("""
                SELECT COALESCE(NULLIF(a.codigo_pagamento, ''), 'OUTRO') code, COALESCE(SUM(a.valor), 0) total, COUNT(*) visits
                FROM atendimento a JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
                WHERE""" + VISIT_FILTER + "GROUP BY code ORDER BY total DESC, code",
                params(clinicId, dentistId, start, end),
                (rs, row) -> new PaymentRow(rs.getString("code"), rs.getBigDecimal("total"), rs.getLong("visits"))));
    }

    @Override
    public Set<DayOfWeek> workWeekdays(Long clinicId, Long dentistId, LocalDate start, LocalDate end) {
        return read(() -> {
            Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
            // DAYOFWEEK do MySQL: 1 = domingo ... 7 = sábado.
            jdbc.query("SELECT DISTINCT DAYOFWEEK(m.data_mapa) d FROM mapa_diario m WHERE" + MAP_FILTER
                            + "AND m.data_mapa >= :start AND m.data_mapa < :end",
                    params(clinicId, dentistId, start, end), rs -> {
                        days.add(DayOfWeek.SUNDAY.plus(rs.getInt("d") - 1L));
                    });
            return days;
        });
    }

    @Override
    public Pending pending(Long clinicId, Long dentistId, LocalDate today) {
        MapSqlParameterSource params = params(clinicId, dentistId, today, today);
        return read(() -> {
            // Um mapa por dentista por dia: conta mapas e lista os dias.
            List<LocalDate> openMaps = jdbc.query("SELECT m.data_mapa FROM mapa_diario m WHERE" + MAP_FILTER
                    + "AND m.status = 'ABERTO' AND m.data_mapa < :start ORDER BY m.data_mapa", params, (rs, row) -> date(rs, "data_mapa"));
            AppointmentsWithoutOutcome appointments = jdbc.queryForObject("""
                    SELECT COUNT(*) total, MIN(ag.data_hora) oldest FROM agendamento ag
                    WHERE""" + APPOINTMENT_FILTER + "AND ag.status IN ('AGENDADO', 'CONFIRMADO', 'EM_ATENDIMENTO') AND ag.data_hora < :start",
                    params, (rs, row) -> new AppointmentsWithoutOutcome(rs.getLong("total"),
                            rs.getTimestamp("oldest") == null ? null : rs.getTimestamp("oldest").toLocalDateTime().toLocalDate()));
            List<String> lowStock = jdbc.query("""
                    SELECT i.nome FROM insumo i
                    WHERE i.id_clinica = :clinicId AND i.ativo = 1 AND i.estoque_atual <= i.estoque_minimo ORDER BY i.nome""",
                    params, (rs, row) -> rs.getString("nome"));
            UncheckedVouchers vouchers = jdbc.queryForObject("""
                    SELECT COUNT(*) total, COALESCE(SUM(v.valor), 0) amount, MIN(m.data_mapa) oldest
                    FROM vale v JOIN mapa_diario m ON m.id_mapa_diario = v.id_mapa_diario
                    WHERE""" + MAP_FILTER + "AND COALESCE(v.conferido, 0) = 0",
                    params, (rs, row) -> new UncheckedVouchers(rs.getLong("total"), rs.getBigDecimal("amount"), date(rs, "oldest")));
            return new Pending(new OpenMaps(openMaps.size(), openMaps.stream().distinct().limit(MAX_LISTED).toList()), appointments,
                    new LowStock(lowStock.size(), lowStock.stream().limit(MAX_LISTED).toList()), vouchers);
        });
    }

    @Override
    public Recall recall(Long clinicId, LocalDate lastVisitBefore, LocalDate today, int offset, int limit) {
        MapSqlParameterSource params = params(clinicId, null, lastVisitBefore, today)
                .addValue("offset", offset, Types.INTEGER).addValue("limit", limit, Types.INTEGER);
        return read(() -> jdbc.query("""
                    SELECT p.id_paciente, p.nome, p.telefone, lv.last_visit, COUNT(*) OVER () total,
                           (SELECT pr.nome FROM agendamento a2 JOIN procedimento pr ON pr.id_procedimento = a2.id_procedimento
                            WHERE a2.id_paciente = p.id_paciente AND a2.id_clinica = :clinicId AND a2.status = 'CONCLUIDO'
                              AND DATE(a2.data_hora) = lv.last_visit
                            ORDER BY a2.data_hora DESC, a2.id_agendamento DESC LIMIT 1) last_procedure
                    FROM paciente p
                    JOIN (SELECT visits.id_paciente, MAX(visits.visit_date) last_visit FROM (
                              SELECT ag.id_paciente, DATE(ag.data_hora) visit_date FROM agendamento ag
                              WHERE ag.id_clinica = :clinicId AND ag.status = 'CONCLUIDO'
                              UNION ALL
                              SELECT a.id_paciente, m.data_mapa FROM atendimento a JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
                              WHERE m.id_clinica = :clinicId AND a.id_paciente IS NOT NULL) visits
                          GROUP BY visits.id_paciente) lv ON lv.id_paciente = p.id_paciente
                    WHERE p.id_clinica = :clinicId AND p.ativo = TRUE AND lv.last_visit < :start
                      AND NOT EXISTS (SELECT 1 FROM agendamento f WHERE f.id_paciente = p.id_paciente AND f.id_clinica = :clinicId
                                      AND f.status IN ('AGENDADO', 'CONFIRMADO', 'EM_ATENDIMENTO') AND f.data_hora >= :end)
                    ORDER BY lv.last_visit DESC, p.nome, p.id_paciente
                    LIMIT :limit OFFSET :offset""", params, rs -> {
            List<RecallPatient> patients = new ArrayList<>();
            long total = 0;
            while (rs.next()) {
                total = rs.getLong("total");
                patients.add(new RecallPatient(rs.getLong("id_paciente"), rs.getString("nome"), rs.getString("telefone"),
                        date(rs, "last_visit"), rs.getString("last_procedure")));
            }
            return new Recall(total, List.copyOf(patients));
        }));
    }

    @Override
    public Optional<YearMonth> lastMonthWithData(Long clinicId, Long dentistId) {
        return read(() -> {
            LocalDate last = jdbc.queryForObject("SELECT MAX(m.data_mapa) FROM mapa_diario m WHERE" + MAP_FILTER,
                    params(clinicId, dentistId, null, null), (rs, row) -> date(rs, 1));
            return Optional.ofNullable(last).map(YearMonth::from);
        });
    }

    private static MapSqlParameterSource params(Long clinicId, Long dentistId, LocalDate start, LocalDate end) {
        return new MapSqlParameterSource()
                .addValue("clinicId", clinicId, Types.BIGINT)
                .addValue("dentistId", dentistId, Types.BIGINT)
                .addValue("start", start == null ? null : Date.valueOf(start), Types.DATE)
                .addValue("end", end == null ? null : Date.valueOf(end), Types.DATE);
    }

    private static LocalDate date(ResultSet rs, String column) throws SQLException {
        Date value = rs.getDate(column);
        return value == null ? null : value.toLocalDate();
    }

    private static LocalDate date(ResultSet rs, int column) throws SQLException {
        Date value = rs.getDate(column);
        return value == null ? null : value.toLocalDate();
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static long value(Long value) {
        return value == null ? 0 : value;
    }

    private static <T> T read(Supplier<T> query) {
        try {
            return query.get();
        } catch (DataAccessException exception) {
            throw new DatabaseException(Failures.DATABASE_ERROR, "Erro ao consultar o painel da clínica.", exception);
        }
    }
}
