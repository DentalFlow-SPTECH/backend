package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.application.out.DentistScheduleRepository;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.domain.dentist.DentistSchedule.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static dental.flow.api.adapters.rest.out.persistence.repository.ClinicOverviewRepositoryImpl.VISIT_DENTIST;

@Repository
public class DentistScheduleJdbcRepository implements DentistScheduleRepository {
    private static final String BOOKING_END = "TIMESTAMPADD(MINUTE, IF(p.duracao_minutos > 0, p.duracao_minutos, 30), a.data_hora)";
    private static final String VISITS = """
            FROM atendimento a JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
            WHERE m.id_clinica = :clinic AND m.data_mapa >= :start AND m.data_mapa < :end AND
            """ + VISIT_DENTIST + " = :dentist ";
    private final JdbcClient jdbc;
    private final DentistJpaRepository dentists;
    private final ClinicOverviewRepositoryImpl overview;

    public DentistScheduleJdbcRepository(JdbcClient jdbc, DentistJpaRepository dentists, ClinicOverviewRepositoryImpl overview) {
        this.jdbc = jdbc;
        this.dentists = dentists;
        this.overview = overview;
    }

    @Override
    public void lockDentist(Long clinicId, Long dentistId) {
        dentists.findByIdAndClinic_Id(dentistId, clinicId)
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Dentista não encontrado."));
    }

    @Override
    public List<WorkHours> hours(Long dentistId) {
        return jdbc.sql("SELECT dia_semana, inicio, fim FROM dentista_jornada WHERE id_dentista = :id ORDER BY dia_semana, inicio")
                .param("id", dentistId).query((rs, row) -> new WorkHours(rs.getInt(1), rs.getObject(2, LocalTime.class),
                        rs.getObject(3, LocalTime.class))).list();
    }

    @Override
    public List<Block> blocks(Long dentistId, LocalDateTime start, LocalDateTime end) {
        return jdbc.sql("""
                SELECT id, inicio, fim, tipo, motivo FROM dentista_bloqueio
                WHERE id_dentista = :id AND inicio < :end AND fim > :start ORDER BY inicio
                """).param("id", dentistId).param("start", start).param("end", end)
                .query((rs, row) -> new Block(rs.getLong(1), rs.getObject(2, LocalDateTime.class),
                        rs.getObject(3, LocalDateTime.class), BlockType.valueOf(rs.getString(4)), rs.getString(5))).list();
    }

    @Override
    public List<Booking> upcomingBookings(Long clinicId, Long dentistId, LocalDateTime now) {
        return jdbc.sql("SELECT a.data_hora, " + BOOKING_END + """
                 FROM agendamento a JOIN procedimento p ON p.id_procedimento = a.id_procedimento
                WHERE a.id_clinica = :clinic AND a.id_dentista = :dentist
                  AND a.status NOT IN ('CANCELADO', 'FALTOU', 'CONCLUIDO') AND
                """ + BOOKING_END + " > :now ORDER BY a.data_hora")
                .param("clinic", clinicId).param("dentist", dentistId).param("now", now)
                .query((rs, row) -> new Booking(rs.getObject(1, LocalDateTime.class), rs.getObject(2, LocalDateTime.class))).list();
    }

    @Override
    public void replaceHours(Long dentistId, List<WorkHours> hours) {
        jdbc.sql("DELETE FROM dentista_jornada WHERE id_dentista = :id").param("id", dentistId).update();
        for (WorkHours interval : hours) {
            jdbc.sql("INSERT INTO dentista_jornada (id_dentista, dia_semana, inicio, fim) VALUES (:id, :weekday, :start, :end)")
                    .param("id", dentistId).param("weekday", interval.weekday()).param("start", interval.start())
                    .param("end", interval.end()).update();
        }
    }

    @Override
    public Block addBlock(Long dentistId, Block block) {
        var key = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO dentista_bloqueio (id_dentista, inicio, fim, tipo, motivo) VALUES (:id, :start, :end, :type, :reason)")
                .param("id", dentistId).param("start", block.start()).param("end", block.end())
                .param("type", block.type().name()).param("reason", block.reason()).update(key);
        return new Block(key.getKey().longValue(), block.start(), block.end(), block.type(), block.reason());
    }

    @Override
    public boolean deleteBlock(Long dentistId, Long blockId) {
        return jdbc.sql("DELETE FROM dentista_bloqueio WHERE id_dentista = :dentist AND id = :id")
                .param("dentist", dentistId).param("id", blockId).update() == 1;
    }

    @Override
    public Performance performance(Long clinicId, Long dentistId, YearMonth month) {
        var months = new ArrayList<PerformanceMonth>();
        for (YearMonth period = month.minusMonths(5); !period.isAfter(month); period = period.plusMonths(1)) {
            var start = period.atDay(1);
            var end = period.plusMonths(1).atDay(1);
            var lost = overview.lost(clinicId, dentistId, start, end);
            var patients = overview.patients(clinicId, dentistId, start, end);
            var visits = jdbc.sql("SELECT COUNT(*), COALESCE(SUM(a.valor), 0) " + VISITS)
                    .param("clinic", clinicId).param("dentist", dentistId).param("start", start).param("end", end)
                    .query((rs, row) -> new VisitTotals(rs.getLong(1), rs.getBigDecimal(2))).single();
            BigDecimal ticket = visits.count() == 0 ? BigDecimal.ZERO
                    : visits.revenue().divide(BigDecimal.valueOf(visits.count()), 2, RoundingMode.HALF_UP);
            months.add(new PerformanceMonth(period, visits.count(), visits.revenue(), ticket,
                    lost.noShows(), lost.cancellations(), patients.newPatients()));
        }
        var procedures = jdbc.sql("""
                SELECT p.nome, COUNT(*) FROM atendimento a
                JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
                JOIN procedimento p ON p.id_procedimento = a.id_procedimento AND p.id_clinica = m.id_clinica
                WHERE m.id_clinica = :clinic AND m.data_mapa >= :start AND m.data_mapa < :end AND
                """ + VISIT_DENTIST + " = :dentist GROUP BY p.id_procedimento, p.nome ORDER BY COUNT(*) DESC, p.nome LIMIT 5")
                .param("clinic", clinicId).param("dentist", dentistId).param("start", month.atDay(1))
                .param("end", month.plusMonths(1).atDay(1)).query((rs, row) -> new ProcedureCount(rs.getString(1), rs.getLong(2))).list();
        return new Performance(months, procedures);
    }

    private record VisitTotals(long count, BigDecimal revenue) {}
}
