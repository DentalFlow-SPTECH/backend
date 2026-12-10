package dental.flow.api.adapters.rest.in.controller;

import dental.flow.api.adapters.rest.in.controller.dto.response.ApiResponse;
import dental.flow.api.adapters.rest.out.persistence.repository.SupportRepository.Context;
import dental.flow.api.adapters.rest.out.persistence.repository.SupportRepository.Summary;
import dental.flow.api.application.service.SupportTickets;
import dental.flow.api.boot.security.ClinicAccess;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** "Preciso de ajuda": qualquer pessoa da clínica abre pedidos e acompanha os próprios. */
@RestController
@RequestMapping("/support/tickets")
public class SupportController {
    private final SupportTickets support;

    public SupportController(SupportTickets support) {
        this.support = support;
    }

    @GetMapping
    public ApiResponse<Mine> mine() {
        long clinic = ClinicAccess.requireClinic(null);
        var items = support.mine(clinic, ClinicAccess.currentUser().userId());
        return ApiResponse.ok("Pedidos consultados.", new Mine(items, items.stream().filter(Summary::unread).count()));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SupportTickets.Detail>> open(@RequestBody OpenInput input) {
        long clinic = ClinicAccess.requireClinic(null);
        var detail = support.open(clinic, ClinicAccess.currentUser().userId(), input.text(),
                new Context(input.screen(), input.version(), input.browser(), input.lastError()));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("Pedido enviado.", detail));
    }

    @GetMapping("/{id}")
    public ApiResponse<SupportTickets.Detail> read(@PathVariable long id) {
        long clinic = ClinicAccess.requireClinic(null);
        return ApiResponse.ok("Pedido consultado.", support.readOwn(id, clinic, ClinicAccess.currentUser().userId()));
    }

    @PostMapping("/{id}/messages")
    public ApiResponse<SupportTickets.Detail> reply(@PathVariable long id, @RequestBody ReplyInput input) {
        long clinic = ClinicAccess.requireClinic(null);
        return ApiResponse.ok("Resposta enviada.", support.replyFromClinic(id, clinic, ClinicAccess.currentUser().userId(), input.text()));
    }

    public record OpenInput(String text, String screen, String version, String browser, String lastError) {}
    public record ReplyInput(String text) {}
    public record Mine(List<Summary> items, long unread) {}
}
