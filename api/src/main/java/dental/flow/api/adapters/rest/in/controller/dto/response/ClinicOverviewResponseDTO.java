package dental.flow.api.adapters.rest.in.controller.dto.response;

import dental.flow.api.domain.dashboard.ClinicOverviewData.AppointmentsWithoutOutcome;
import dental.flow.api.domain.dashboard.ClinicOverviewData.LowStock;
import dental.flow.api.domain.dashboard.ClinicOverviewData.OpenMaps;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Pending;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Recall;
import dental.flow.api.domain.dashboard.ClinicOverviewData.UncheckedVouchers;
import dental.flow.api.domain.user.Permission;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Painel do dono (GET /dashboard/overview). Valores em reais; participações em percentual (0–100).
 * Campo null quer dizer "sem dado" (por exemplo, resultado real com filtro de dentista, porque o material é da clínica).
 */
public record ClinicOverviewResponseDTO(
        int year,
        int month,
        Long dentistId,
        LocalDate today,
        /* IN_PROGRESS (mês corrente), CLOSED (mês passado) ou FUTURE. */
        String status,
        Totals current,
        Comparison previous,
        Comparison previousYear,
        Forecast forecast,
        Lost lost,
        Patients patients,
        List<TrendPoint> trend,
        List<DentistRow> dentists,
        List<ProcedureRow> procedures,
        List<PaymentRow> payments,
        BigDecimal cardFees,
        Pending pending,
        Recall recall,
        MonthRef lastMonthWithData
) {
    public ClinicOverviewResponseDTO forPermissions(Set<Permission> permissions) {
        if (pending == null) {
            return this;
        }
        boolean seesMaps = permissions.contains(Permission.MAP_READ);
        var visiblePending = new Pending(
                seesMaps ? pending.openMaps() : new OpenMaps(0, List.of()),
                permissions.contains(Permission.AGENDA_READ) ? pending.appointmentsWithoutOutcome() : new AppointmentsWithoutOutcome(0, null),
                permissions.contains(Permission.INVENTORY_READ) ? pending.lowStock() : new LowStock(0, List.of()),
                seesMaps ? pending.uncheckedVouchers() : new UncheckedVouchers(0, BigDecimal.ZERO, null));
        return new ClinicOverviewResponseDTO(year, month, dentistId, today, status, current, previous, previousYear, forecast,
                lost, patients, trend, dentists, procedures, payments, cardFees, visiblePending, recall, lastMonthWithData);
    }

    /** Resultado real = saldo final dos mapas (bruto − descontos − despesas) − custo do material que saiu do estoque. */
    public record Totals(BigDecimal gross, BigDecimal finalBalance, BigDecimal materialCost, BigDecimal realResult,
                         long workedDays, LocalDate lastMapDate) {
    }

    public record Comparison(int year, int month, BigDecimal gross, BigDecimal realResult, Lost lost, Patients patients) {
    }

    /** Média por dia com mapa × dias de atendimento que faltam (dias da semana em que a clínica atendeu nos últimos 90 dias). */
    public record Forecast(BigDecimal averagePerDay, long remainingWorkDays, BigDecimal projectedGross) {
    }

    public record Lost(long noShows, long cancellations, BigDecimal value) {
    }

    public record Patients(long attended, long newPatients, long recurring) {
    }

    public record TrendPoint(int year, int month, BigDecimal gross, BigDecimal realResult) {
    }

    public record DentistRow(Long dentistId, String name, BigDecimal gross, long visits, BigDecimal averageTicket,
                             long noShows, BigDecimal share) {
    }

    public record ProcedureRow(Long procedureId, String name, long count, BigDecimal gross, BigDecimal share) {
    }

    public record PaymentRow(String code, BigDecimal value, long count, BigDecimal share) {
    }

    public record MonthRef(int year, int month) {
    }
}
