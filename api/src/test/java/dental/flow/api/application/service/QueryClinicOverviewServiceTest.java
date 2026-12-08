package dental.flow.api.application.service;

import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO;
import dental.flow.api.application.out.ClinicOverviewRepository;
import dental.flow.api.boot.exception.DomainException;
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
import dental.flow.api.domain.dashboard.ClinicOverviewData.UncheckedVouchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class QueryClinicOverviewServiceTest {
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    // Quarta-feira, 28/10/2026, como nos dados da demonstração.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-28T15:00:00Z"), ZONE);
    private static final LocalDate OCT = LocalDate.of(2026, 10, 1);
    private static final LocalDate NOV = LocalDate.of(2026, 11, 1);
    private static final LocalDate SEP = LocalDate.of(2026, 9, 1);

    private ClinicOverviewRepository repository;
    private QueryClinicOverviewService service;

    @BeforeEach
    void setUp() {
        repository = mock(ClinicOverviewRepository.class);
        service = new QueryClinicOverviewService(repository, CLOCK);
        when(repository.monthTotals(anyLong(), any(), any(), any())).thenReturn(MonthTotals.empty());
        when(repository.materialCost(anyLong(), any(), any())).thenReturn(BigDecimal.ZERO);
        when(repository.trend(anyLong(), any(), any(), any())).thenReturn(List.of());
        when(repository.lost(anyLong(), any(), any(), any())).thenReturn(new Lost(0, 0, BigDecimal.ZERO));
        when(repository.patients(anyLong(), any(), any(), any())).thenReturn(new Patients(0, 0));
        when(repository.workWeekdays(anyLong(), any(), any(), any())).thenReturn(Set.of());
        when(repository.pending(anyLong(), any(), any())).thenReturn(new Pending(new OpenMaps(0, List.of()),
                new AppointmentsWithoutOutcome(0, null), new LowStock(0, List.of()), new UncheckedVouchers(0, BigDecimal.ZERO, null)));
        when(repository.recall(anyLong(), any(), any(), anyInt(), anyInt())).thenReturn(new Recall(0, List.of()));
        when(repository.lastMonthWithData(anyLong(), any())).thenReturn(Optional.empty());
    }

    private static long anyLong() {
        return org.mockito.ArgumentMatchers.anyLong();
    }

    @Test
    void currentMonthGetsForecastRealResultAndShares() {
        when(repository.monthTotals(1L, null, OCT, NOV)).thenReturn(new MonthTotals(
                new BigDecimal("40750.00"), new BigDecimal("31030.00"), new BigDecimal("605.00"), 23, LocalDate.of(2026, 10, 28)));
        when(repository.materialCost(1L, OCT, NOV)).thenReturn(new BigDecimal("4584.50"));
        when(repository.monthTotals(1L, null, SEP, OCT)).thenReturn(new MonthTotals(
                new BigDecimal("60095.00"), new BigDecimal("50373.00"), new BigDecimal("582.00"), 22, LocalDate.of(2026, 9, 30)));
        when(repository.materialCost(1L, SEP, OCT)).thenReturn(new BigDecimal("4906.70"));
        when(repository.workWeekdays(eq(1L), isNull(), any(), eq(NOV))).thenReturn(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
        when(repository.dentists(1L, null, OCT, NOV)).thenReturn(List.of(
                new DentistRow(3L, "Dra. Júlia Costa", new BigDecimal("18120.00"), 51, 3),
                new DentistRow(2L, "Dr. Bruno Reis", new BigDecimal("22630.00"), 78, 4),
                new DentistRow(9L, "Sem atendimento", BigDecimal.ZERO, 0, 0)));
        when(repository.procedures(1L, null, OCT, NOV)).thenReturn(List.of(new ProcedureRow(1L, "Restauração", 34, new BigDecimal("8325.00"))));
        when(repository.payments(1L, null, OCT, NOV)).thenReturn(List.of(
                new PaymentRow("CARTAO", new BigDecimal("30000.00"), 70), new PaymentRow("PIX", new BigDecimal("10750.00"), 40)));
        when(repository.trend(1L, null, YearMonth.of(2025, 11), YearMonth.of(2026, 10))).thenReturn(List.of(
                new MonthPoint(2025, 11, null, null, BigDecimal.ZERO, 0),
                new MonthPoint(2026, 10, new BigDecimal("40750.00"), new BigDecimal("31030.00"), new BigDecimal("4584.50"), 23)));
        when(repository.lastMonthWithData(1L, null)).thenReturn(Optional.of(YearMonth.of(2026, 10)));

        ClinicOverviewResponseDTO overview = service.query(2026, 10, 1L, null);

        assertEquals("IN_PROGRESS", overview.status());
        assertEquals(LocalDate.of(2026, 10, 28), overview.today());
        assertEquals(new BigDecimal("26445.50"), overview.current().realResult());
        assertEquals(new BigDecimal("45466.30"), overview.previous().realResult());
        assertEquals(new BigDecimal("60095.00"), overview.previous().gross());
        assertEquals(2025, overview.previousYear().year());
        assertEquals(10, overview.previousYear().month());
        assertNull(overview.previousYear().gross());
        // 29 e 30 de outubro (quinta e sexta); 31 é sábado.
        assertEquals(2, overview.forecast().remainingWorkDays());
        assertEquals(new BigDecimal("1771.74"), overview.forecast().averagePerDay());
        assertEquals(new BigDecimal("44293.48"), overview.forecast().projectedGross());
        assertEquals(new BigDecimal("44.5"), overview.dentists().get(0).share());
        assertEquals(new BigDecimal("355.29"), overview.dentists().get(0).averageTicket());
        assertEquals(new BigDecimal("0.00"), overview.dentists().get(2).averageTicket());
        assertEquals(new BigDecimal("20.4"), overview.procedures().get(0).share());
        assertEquals(new BigDecimal("73.6"), overview.payments().get(0).share());
        assertNull(overview.trend().get(0).gross());
        assertNull(overview.trend().get(0).realResult());
        assertEquals(new BigDecimal("26445.50"), overview.trend().get(1).realResult());
        assertEquals(2026, overview.lastMonthWithData().year());
        verify(repository).recall(1L, LocalDate.of(2026, 4, 28), LocalDate.of(2026, 10, 28), 0, 4);
    }

    @Test
    void recallValidatesPaginationAndUsesTheClinic() {
        assertThrows(DomainException.class, () -> service.recall(1L, -1, 20));
        assertThrows(DomainException.class, () -> service.recall(1L, 0, 0));
        assertThrows(DomainException.class, () -> service.recall(1L, 0, 51));
        assertEquals(0, service.recall(1L, 20, 20).total());
        verify(repository).recall(1L, LocalDate.of(2026, 4, 28), LocalDate.of(2026, 10, 28), 20, 20);
    }

    @Test
    void forecastUsesDefaultWeekdaysAndCountsTodayWhenNoMapYet() {
        when(repository.monthTotals(1L, null, OCT, NOV)).thenReturn(new MonthTotals(
                new BigDecimal("1000.00"), new BigDecimal("800.00"), BigDecimal.ZERO, 2, LocalDate.of(2026, 10, 27)));

        ClinicOverviewResponseDTO overview = service.query(2026, 10, 1L, null);

        // Hoje (28, quarta) ainda sem mapa: 28, 29 e 30.
        assertEquals(3, overview.forecast().remainingWorkDays());
        assertEquals(new BigDecimal("2500.00"), overview.forecast().projectedGross());
    }

    @Test
    void dentistFilterHasNoRealResultBecauseMaterialBelongsToTheClinic() {
        when(repository.monthTotals(1L, 3L, OCT, NOV)).thenReturn(new MonthTotals(
                new BigDecimal("18120.00"), new BigDecimal("15000.00"), BigDecimal.ZERO, 20, LocalDate.of(2026, 10, 28)));
        when(repository.trend(1L, 3L, YearMonth.of(2025, 11), YearMonth.of(2026, 10))).thenReturn(List.of(
                new MonthPoint(2026, 10, new BigDecimal("18120.00"), new BigDecimal("15000.00"), new BigDecimal("4584.50"), 20)));

        ClinicOverviewResponseDTO overview = service.query(2026, 10, 1L, 3L);

        assertNull(overview.current().realResult());
        assertNull(overview.current().materialCost());
        assertNull(overview.previous().realResult());
        assertNull(overview.previous().gross());
        assertNull(overview.trend().get(0).realResult());
        verify(repository, never()).materialCost(anyLong(), any(), any());
    }

    @Test
    void pastAndFutureMonthsHaveNoForecast() {
        when(repository.monthTotals(1L, null, SEP, OCT)).thenReturn(new MonthTotals(
                new BigDecimal("60095.00"), new BigDecimal("50373.00"), BigDecimal.ZERO, 22, LocalDate.of(2026, 9, 30)));

        ClinicOverviewResponseDTO closed = service.query(2026, 9, 1L, null);
        assertEquals("CLOSED", closed.status());
        assertNull(closed.forecast());
        assertEquals(new BigDecimal("50373.00"), closed.current().realResult());

        ClinicOverviewResponseDTO future = service.query(2026, 12, 1L, null);
        assertEquals("FUTURE", future.status());
        assertNull(future.forecast());
        assertNull(future.current().realResult());
        assertNull(future.lastMonthWithData());

        ClinicOverviewResponseDTO empty = service.query(2026, 10, 1L, null);
        assertNull(empty.forecast(), "mês corrente sem nenhum mapa não tem previsão");
        assertNull(empty.current().realResult());
    }

    @Test
    void rejectsInvalidFilters() {
        assertThrows(DomainException.class, () -> service.query(null, 10, 1L, null));
        assertThrows(DomainException.class, () -> service.query(1999, 10, 1L, null));
        assertThrows(DomainException.class, () -> service.query(2101, 10, 1L, null));
        assertThrows(DomainException.class, () -> service.query(2026, 0, 1L, null));
        assertThrows(DomainException.class, () -> service.query(2026, 13, 1L, null));
        assertThrows(DomainException.class, () -> service.query(2026, null, 1L, null));
        assertThrows(DomainException.class, () -> service.query(2026, 10, null, null));
        assertThrows(DomainException.class, () -> service.query(2026, 10, 0L, null));
        assertThrows(DomainException.class, () -> service.query(2026, 10, 1L, 0L));
    }
}
