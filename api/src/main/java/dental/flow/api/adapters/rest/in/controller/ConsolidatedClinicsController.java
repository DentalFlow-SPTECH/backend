package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.application.in.QueryClinicOverviewUseCase;
import dental.flow.api.application.out.InsuranceClaimRepository.Totals;
import dental.flow.api.application.service.InsuranceClaimService;
import dental.flow.api.boot.security.ClinicAccess;
import dental.flow.api.domain.user.Permission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
public class ConsolidatedClinicsController {
    private final QueryClinicOverviewUseCase dashboard;
    private final InsuranceClaimService claims;

    public ConsolidatedClinicsController(QueryClinicOverviewUseCase dashboard, InsuranceClaimService claims) {
        this.dashboard = dashboard;
        this.claims = claims;
    }

    @GetMapping("/dashboard/clinics")
    public ApiResponse<List<DashboardRow>> dashboard(@RequestParam int year, @RequestParam int month) {
        var rows = ClinicAccess.ownedClinics(Permission.DASHBOARD_READ).stream().map(clinic -> {
            var overview = dashboard.query(year, month, clinic.id(), null);
            var pending = overview.pending();
            long issues = pending == null ? 0 : pending.openMaps().count() + pending.appointmentsWithoutOutcome().count()
                    + pending.lowStock().count() + pending.uncheckedVouchers().count();
            BigDecimal gross = overview.current().workedDays() == 0 ? null : overview.current().gross();
            return new DashboardRow(clinic.id(), clinic.name(), gross, overview.current().realResult(),
                    overview.dentists().stream().mapToLong(row -> row.visits()).sum(), overview.lost().noShows(), issues,
                    overview.previous().gross(), overview.previous().realResult());
        }).toList();
        return ApiResponse.ok("Painel de clínicas consultado.", rows);
    }

    @GetMapping("/insurance-claims/clinics")
    public ApiResponse<List<InsuranceRow>> insurance(@RequestParam int year, @RequestParam int month) {
        var rows = ClinicAccess.ownedClinics(Permission.CLAIM_READ).stream().map(clinic ->
                new InsuranceRow(clinic.id(), clinic.name(), claims.summary(clinic.id(), year, month, null).totals())).toList();
        return ApiResponse.ok("Convênios por clínica consultados.", rows);
    }

    public record DashboardRow(Long id, String name, BigDecimal gross, BigDecimal realResult, long visits, long noShows,
                               long issues, BigDecimal previousGross, BigDecimal previousResult) {}
    public record InsuranceRow(Long id, String name, Totals totals) {}
}
