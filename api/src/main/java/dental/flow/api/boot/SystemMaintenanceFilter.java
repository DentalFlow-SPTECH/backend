package dental.flow.api.boot;

import dental.flow.api.application.service.SystemBackups;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class SystemMaintenanceFilter extends OncePerRequestFilter {
    private final SystemBackups backups;
    private int active;

    public SystemMaintenanceFilter(SystemBackups backups) {
        this.backups = backups;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return path.startsWith("/system/") || path.equals("/actuator/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!enter()) {
            response.setStatus(503);
            response.setContentType("application/json");
            response.getWriter().write("{\"status\":503,\"message\":\"Restauração em andamento.\"}");
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            leave();
        }
    }

    private synchronized boolean enter() {
        if (backups.restoring()) {
            return false;
        }
        active++;
        return true;
    }

    private synchronized void leave() {
        active--;
    }

    @Scheduled(fixedDelay = 1000)
    synchronized void acknowledgeWhenDrained() throws IOException {
        if (active == 0 && backups.restoring()) {
            backups.acknowledgeDrain();
        }
    }
}
