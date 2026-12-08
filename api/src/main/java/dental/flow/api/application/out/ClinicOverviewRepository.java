package dental.flow.api.application.out;

import dental.flow.api.domain.dashboard.ClinicOverviewData.DentistRow;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Lost;
import dental.flow.api.domain.dashboard.ClinicOverviewData.MonthPoint;
import dental.flow.api.domain.dashboard.ClinicOverviewData.MonthTotals;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Patients;
import dental.flow.api.domain.dashboard.ClinicOverviewData.PaymentRow;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Pending;
import dental.flow.api.domain.dashboard.ClinicOverviewData.ProcedureRow;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Recall;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Leituras do painel do dono. Períodos são meio-abertos: [start, end). `dentistId` null = clínica inteira. */
public interface ClinicOverviewRepository {
    MonthTotals monthTotals(Long clinicId, Long dentistId, LocalDate start, LocalDate end);

    BigDecimal materialCost(Long clinicId, LocalDate start, LocalDate end);

    /** Um ponto por mês entre start e end, inclusive os meses sem mapa (workedDays = 0). */
    List<MonthPoint> trend(Long clinicId, Long dentistId, YearMonth first, YearMonth last);

    Lost lost(Long clinicId, Long dentistId, LocalDate start, LocalDate end);

    Patients patients(Long clinicId, Long dentistId, LocalDate start, LocalDate end);

    List<DentistRow> dentists(Long clinicId, Long dentistId, LocalDate start, LocalDate end);

    List<ProcedureRow> procedures(Long clinicId, Long dentistId, LocalDate start, LocalDate end);

    List<PaymentRow> payments(Long clinicId, Long dentistId, LocalDate start, LocalDate end);

    Set<DayOfWeek> workWeekdays(Long clinicId, Long dentistId, LocalDate start, LocalDate end);

    Pending pending(Long clinicId, Long dentistId, LocalDate today);

    Recall recall(Long clinicId, LocalDate lastVisitBefore, LocalDate today, int offset, int limit);

    Optional<YearMonth> lastMonthWithData(Long clinicId, Long dentistId);
}
