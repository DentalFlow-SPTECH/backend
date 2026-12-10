package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.application.service.SupportTickets;
import dental.flow.api.boot.security.ClinicAccess;
import dental.flow.api.boot.security.SecurityAuditService;
import org.springframework.web.bind.annotation.*;

/** Fila de pedidos de ajuda para a equipe técnica (perfil ADMIN, protegido em /system/**). */
@RestController
@RequestMapping("/system/support")
public class SystemSupportController {
    private final SupportTickets support;
    private final SecurityAuditService audit;

    public SystemSupportController(SupportTickets support, SecurityAuditService audit) {
        this.support = support;
        this.audit = audit;
    }

    @GetMapping
    public ApiResponse<SupportTickets.Queue> queue(@RequestParam(defaultValue = "ABERTO") String status) {
        return ApiResponse.ok("Pedidos consultados.", support.queue(status));
    }

    @GetMapping("/{id}")
    public ApiResponse<SupportTickets.Detail> read(@PathVariable long id) {
        return ApiResponse.ok("Pedido consultado.", support.read(id));
    }

    @PostMapping("/{id}/messages")
    public ApiResponse<SupportTickets.Detail> reply(@PathVariable long id, @RequestBody SupportController.ReplyInput input) {
        long actor = ClinicAccess.currentUser().userId();
        var detail = support.replyFromTeam(id, actor, input.text());
        audit.recordMutation("suporte_pedido", "SUPORTE_RESPONDIDO", id, actor);
        return ApiResponse.ok("Resposta enviada para a clínica.", detail);
    }

    @PostMapping("/{id}/resolve")
    public ApiResponse<SupportTickets.Detail> resolve(@PathVariable long id) {
        long actor = ClinicAccess.currentUser().userId();
        var detail = support.resolve(id);
        audit.recordMutation("suporte_pedido", "SUPORTE_RESOLVIDO", id, actor);
        return ApiResponse.ok("Pedido marcado como resolvido.", detail);
    }
}
