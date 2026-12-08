package dental.flow.api.domain.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Números brutos que o painel do dono lê do banco. As contas (previsão, participação, ticket) ficam no serviço.
 * Valor ausente chega como null: o painel mostra "sem dado" em vez de zero.
 */
public final class ClinicOverviewData {
    private ClinicOverviewData() {
    }

    /** Mapas do dia do período: faturamento (bruto), saldo final, taxas de cartão e dias com mapa. */
    public record MonthTotals(BigDecimal gross, BigDecimal finalBalance, BigDecimal cardFees, long workedDays, LocalDate lastMapDate) {
        public static MonthTotals empty() {
            return new MonthTotals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0, null);
        }
    }

    /** Um mês da série: material é o custo das saídas de estoque da clínica (não dá para separar por dentista). */
    public record MonthPoint(int year, int month, BigDecimal gross, BigDecimal finalBalance, BigDecimal materialCost, long workedDays) {
    }

    /** Consultas perdidas: faltas e cancelamentos, pelo preço do procedimento marcado. */
    public record Lost(long noShows, long cancellations, BigDecimal value) {
    }

    public record Patients(long attended, long newPatients) {
    }

    public record DentistRow(Long dentistId, String name, BigDecimal gross, long visits, long noShows) {
    }

    public record ProcedureRow(Long procedureId, String name, long count, BigDecimal gross) {
    }

    public record PaymentRow(String code, BigDecimal value, long count) {
    }

    /** O que está pendente hoje, independente do mês aberto no painel. */
    public record Pending(OpenMaps openMaps, AppointmentsWithoutOutcome appointmentsWithoutOutcome,
                          LowStock lowStock, UncheckedVouchers uncheckedVouchers) {
    }

    public record OpenMaps(long count, List<LocalDate> dates) {
    }

    public record AppointmentsWithoutOutcome(long count, LocalDate oldestDate) {
    }

    public record LowStock(long count, List<String> names) {
    }

    public record UncheckedVouchers(long count, BigDecimal total, LocalDate oldestDate) {
    }

    public record RecallPatient(Long patientId, String name, String phone, LocalDate lastVisit, String procedure) {
    }

    /** Pacientes sem consulta há mais de 6 meses e sem nada marcado. */
    public record Recall(long total, List<RecallPatient> patients) {
    }
}
