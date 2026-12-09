package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.application.out.InsuranceClaimRepository.Item;
import dental.flow.api.application.out.InsuranceClaimRepository.Visit;
import dental.flow.api.application.service.InsuranceClaimService;
import dental.flow.api.application.service.InsuranceClaimService.Detail;
import dental.flow.api.application.service.InsuranceClaimService.Input;
import dental.flow.api.application.service.InsuranceClaimService.Overview;
import dental.flow.api.boot.security.ClinicAccess;
import dental.flow.api.boot.security.SecurityAuditService;
import dental.flow.api.domain.insurance.InsuranceClaim.Action;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/insurance-claims")
@Tag(name = "Cobranças de convênio")
public class InsuranceClaimController {
    public record CreateRequest(@NotNull @Positive Long visitId, @NotNull Input details) {}

    public record EditRequest(@NotNull @PositiveOrZero Long version, @NotNull Input details) {}

    public record EventRequest(@NotNull @PositiveOrZero Long version, @NotNull Action action,
                               BigDecimal amount, String note, LocalDate date) {}

    private final InsuranceClaimService service;
    private final SecurityAuditService audit;

    public InsuranceClaimController(InsuranceClaimService service, SecurityAuditService audit) {
        this.service = service;
        this.audit = audit;
    }

    @GetMapping
    public ApiResponse<List<Item>> list(@RequestParam int year, @RequestParam int month,
                                        @RequestParam(required = false) Long dentistId) {
        return ApiResponse.ok("Cobranças consultadas.", service.list(ClinicAccess.requireClinic(null), year, month, dentistId));
    }

    @GetMapping("/eligible")
    public ApiResponse<List<Visit>> eligible(@RequestParam int year, @RequestParam int month,
                                             @RequestParam(required = false) Long dentistId,
                                             @RequestParam(required = false) Long mapId) {
        return ApiResponse.ok("Atendimentos de convênio consultados.",
                service.eligible(ClinicAccess.requireClinic(null), year, month, dentistId, mapId));
    }

    @GetMapping("/summary")
    public ApiResponse<Overview> summary(@RequestParam int year, @RequestParam int month,
                                          @RequestParam(required = false) Long dentistId) {
        return ApiResponse.ok("Resumo de convênios consultado.", service.summary(ClinicAccess.requireClinic(null), year, month, dentistId));
    }

    @GetMapping("/{id}")
    public ApiResponse<Detail> get(@PathVariable long id) {
        return ApiResponse.ok("Cobrança consultada.", service.get(ClinicAccess.requireClinic(null), id));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Detail>> create(@Valid @RequestBody CreateRequest request) {
        var actor = ClinicAccess.currentUser();
        var saved = service.create(actor.clinicId(), actor.userId(), request.visitId(), request.details());
        audit.recordMutation("cobranca_convenio", "CADASTRO_CRIADO", saved.item().claim().id(), actor.userId());
        return ResponseEntity.status(201).body(ApiResponse.created("Cobrança registrada.", saved));
    }

    @PutMapping("/{id}")
    public ApiResponse<Detail> edit(@PathVariable long id, @Valid @RequestBody EditRequest request) {
        var actor = ClinicAccess.currentUser();
        var saved = service.edit(actor.clinicId(), actor.userId(), id, request.version(), request.details());
        audit.recordMutation("cobranca_convenio", "CADASTRO_EDITADO", id, actor.userId());
        return ApiResponse.ok("Cobrança atualizada.", saved);
    }

    @PostMapping("/{id}/events")
    public ApiResponse<Detail> record(@PathVariable long id, @Valid @RequestBody EventRequest request) {
        var actor = ClinicAccess.currentUser();
        var saved = service.record(actor.clinicId(), actor.userId(), id, request.version(), request.action(), request.amount(), request.note(), request.date());
        audit.recordMutation("cobranca_convenio", "STATUS_ALTERADO", id, actor.userId());
        return ApiResponse.ok("Histórico da cobrança atualizado.", saved);
    }
}
