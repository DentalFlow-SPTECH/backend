package dental.flow.api.adapters.rest.in.controller.dto.response;

import dental.flow.api.domain.dashboard.ClinicOverviewData.Pending;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Recall;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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
