package dental.flow.api.application.service;

import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO.Comparison;
import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO.DentistRow;
import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO.Forecast;
import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO.MonthRef;
import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO.PaymentRow;
import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO.ProcedureRow;
import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO.Totals;
import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO.TrendPoint;
import dental.flow.api.application.in.QueryClinicOverviewUseCase;
import dental.flow.api.application.out.ClinicOverviewRepository;
import dental.flow.api.boot.exception.DomainException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.domain.dashboard.ClinicOverviewData;
import dental.flow.api.domain.dashboard.ClinicOverviewData.MonthTotals;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Recall;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Monta o painel do dono: o mês escolhido, a comparação com o anterior, a previsão e o que pede ação hoje. */
@Service
public class QueryClinicOverviewService implements QueryClinicOverviewUseCase {
    static final int TREND_MONTHS = 12;
    static final int RECALL_MONTHS = 6;
    static final int RECALL_LISTED = 4;
    static final int WORKDAY_LOOKBACK_DAYS = 90;
    private static final Set<DayOfWeek> DEFAULT_WORKDAYS = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ClinicOverviewRepository repository;
    private final Clock clock;

    public QueryClinicOverviewService(ClinicOverviewRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public ClinicOverviewResponseDTO query(Integer year, Integer month, Long clinicId, Long dentistId) {
        validate(year, month, clinicId, dentistId);
        YearMonth selected = YearMonth.of(year, month);
        LocalDate start = selected.atDay(1);
        LocalDate end = selected.plusMonths(1).atDay(1);
        LocalDate today = LocalDate.now(clock);
        YearMonth current = YearMonth.from(today);
        String status = selected.equals(current) ? "IN_PROGRESS" : selected.isBefore(current) ? "CLOSED" : "FUTURE";

        MonthTotals totals = repository.monthTotals(clinicId, dentistId, start, end);
        BigDecimal material = dentistId == null ? repository.materialCost(clinicId, start, end) : null;
        List<ClinicOverviewData.DentistRow> dentistRows = repository.dentists(clinicId, dentistId, start, end);
        List<ClinicOverviewData.ProcedureRow> procedureRows = repository.procedures(clinicId, dentistId, start, end);
        List<ClinicOverviewData.PaymentRow> paymentRows = repository.payments(clinicId, dentistId, start, end);
        BigDecimal visitsTotal = dentistRows.stream().map(ClinicOverviewData.DentistRow::gross).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paymentsTotal = paymentRows.stream().map(ClinicOverviewData.PaymentRow::value).reduce(BigDecimal.ZERO, BigDecimal::add);

        return new ClinicOverviewResponseDTO(
                year, month, dentistId, today, status,
                new Totals(totals.gross(), totals.finalBalance(), material, realResult(totals, material),
                        totals.workedDays(), totals.lastMapDate()),
                comparison(clinicId, dentistId, selected.minusMonths(1)),
                comparison(clinicId, dentistId, selected.minusYears(1)),
                "IN_PROGRESS".equals(status) ? forecast(clinicId, dentistId, totals, today, start, end) : null,
                toLost(repository.lost(clinicId, dentistId, start, end)),
                toPatients(repository.patients(clinicId, dentistId, start, end)),
                repository.trend(clinicId, dentistId, selected.minusMonths(TREND_MONTHS - 1L), selected).stream()
                        .map(point -> new TrendPoint(point.year(), point.month(), point.workedDays() == 0 ? null : point.gross(),
                                point.workedDays() == 0 || dentistId != null ? null : point.finalBalance().subtract(point.materialCost())))
                        .toList(),
                dentistRows.stream().map(row -> new DentistRow(row.dentistId(), row.name(), row.gross(), row.visits(),
                        divide(row.gross(), BigDecimal.valueOf(row.visits())), row.noShows(), share(row.gross(), visitsTotal))).toList(),
                procedureRows.stream().map(row -> new ProcedureRow(row.procedureId(), row.name(), row.count(), row.gross(),
                        share(row.gross(), visitsTotal))).toList(),
                paymentRows.stream().map(row -> new PaymentRow(row.code(), row.value(), row.count(), share(row.value(), paymentsTotal))).toList(),
                totals.cardFees(),
                repository.pending(clinicId, dentistId, today),
                repository.recall(clinicId, today.minusMonths(RECALL_MONTHS), today, 0, RECALL_LISTED),
                repository.lastMonthWithData(clinicId, dentistId).map(last -> new MonthRef(last.getYear(), last.getMonthValue())).orElse(null)
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Recall recall(Long clinicId, int offset, int limit) {
        if (offset < 0 || limit < 1 || limit > 50) {
            throw new DomainException(Failures.DOMAIN_ERROR, "Use um deslocamento a partir de zero e consulte até 50 pacientes por vez.");
        }
        LocalDate today = LocalDate.now(clock);
        return repository.recall(clinicId, today.minusMonths(RECALL_MONTHS), today, offset, limit);
    }

    private Comparison comparison(Long clinicId, Long dentistId, YearMonth month) {
        LocalDate start = month.atDay(1);
        LocalDate end = month.plusMonths(1).atDay(1);
        MonthTotals totals = repository.monthTotals(clinicId, dentistId, start, end);
        BigDecimal material = dentistId == null ? repository.materialCost(clinicId, start, end) : null;
        return new Comparison(month.getYear(), month.getMonthValue(), totals.workedDays() == 0 ? null : totals.gross(),
                realResult(totals, material), toLost(repository.lost(clinicId, dentistId, start, end)),
                toPatients(repository.patients(clinicId, dentistId, start, end)));
    }

    /** Sem mapa no mês não há resultado; com filtro de dentista também não, porque o material é da clínica toda. */
    private static BigDecimal realResult(MonthTotals totals, BigDecimal material) {
        if (totals.workedDays() == 0 || material == null) {
            return null;
        }
        return totals.finalBalance().subtract(material);
    }

    private Forecast forecast(Long clinicId, Long dentistId, MonthTotals totals, LocalDate today, LocalDate start, LocalDate end) {
        if (totals.workedDays() == 0) {
            return null;
        }
        Set<DayOfWeek> workdays = repository.workWeekdays(clinicId, dentistId, end.minusDays(WORKDAY_LOOKBACK_DAYS), end);
        if (workdays.isEmpty()) {
            workdays = DEFAULT_WORKDAYS;
        }
        LocalDate last = totals.lastMapDate();
        LocalDate from = last != null && !last.isBefore(today) ? last.plusDays(1) : today;
        if (from.isBefore(start)) {
            from = start;
        }
        long remaining = 0;
        for (LocalDate day = from; day.isBefore(end); day = day.plusDays(1)) {
            if (workdays.contains(day.getDayOfWeek())) {
                remaining++;
            }
        }
        BigDecimal average = divide(totals.gross(), BigDecimal.valueOf(totals.workedDays()));
        return new Forecast(average, remaining, totals.gross().add(average.multiply(BigDecimal.valueOf(remaining))).setScale(2, RoundingMode.HALF_UP));
    }

    private static ClinicOverviewResponseDTO.Lost toLost(ClinicOverviewData.Lost lost) {
        return new ClinicOverviewResponseDTO.Lost(lost.noShows(), lost.cancellations(), lost.value());
    }

    private static ClinicOverviewResponseDTO.Patients toPatients(ClinicOverviewData.Patients patients) {
        return new ClinicOverviewResponseDTO.Patients(patients.attended(), patients.newPatients(),
                patients.attended() - patients.newPatients());
    }

    private static BigDecimal divide(BigDecimal value, BigDecimal by) {
        if (value == null || by == null || by.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return value.divide(by, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal share(BigDecimal part, BigDecimal total) {
        if (part == null || total == null || total.signum() == 0) {
            return BigDecimal.ZERO.setScale(1);
        }
        return part.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP);
    }

    private static void validate(Integer year, Integer month, Long clinicId, Long dentistId) {
        if (year == null || year < 2000 || year > 2100) {
            throw new DomainException(Failures.DOMAIN_ERROR, "O ano deve estar entre 2000 e 2100.");
        }
        if (month == null || month < 1 || month > 12) {
            throw new DomainException(Failures.DOMAIN_ERROR, "O mês deve estar entre 1 e 12.");
        }
        if (clinicId == null || clinicId <= 0) {
            throw new DomainException(Failures.DOMAIN_ERROR, "O identificador da clínica deve ser maior que zero.");
        }
        if (dentistId != null && dentistId <= 0) {
            throw new DomainException(Failures.DOMAIN_ERROR, "O identificador do dentista deve ser maior que zero.");
        }
    }
}
