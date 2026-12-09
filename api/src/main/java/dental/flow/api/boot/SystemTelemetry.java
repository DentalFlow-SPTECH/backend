package dental.flow.api.boot;

import dental.flow.api.adapters.rest.out.persistence.repository.SystemOperationsRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.SystemOperationsRepository.RequestSample;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

@Configuration
@EnableScheduling
public class SystemTelemetry implements WebMvcConfigurer {
    private static final String START = SystemTelemetry.class.getName() + ".start";
    private static final Logger log = LoggerFactory.getLogger(SystemTelemetry.class);
    private final SystemOperationsRepository repository;
    private final Clock clock;
    private final ArrayBlockingQueue<RequestSample> pending = new ArrayBlockingQueue<>(10_000);

    public SystemTelemetry(SystemOperationsRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (handler instanceof HandlerMethod) {
                    request.setAttribute(START, System.nanoTime());
                }
                return true;
            }

            @Override
            public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception failure) {
                if (request.getAttribute(START) instanceof Long start && request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE) != null) {
                    String route = request.getMethod() + " " + request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                    int ms = (int) Math.min(Integer.MAX_VALUE, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
                    pending.offer(new RequestSample(LocalDateTime.now(clock), route, response.getStatus(), ms));
                }
            }
        }).excludePathPatterns("/actuator/**", "/system/**", "/swagger-ui/**", "/v3/api-docs/**", "/error");
    }

    @Scheduled(fixedDelay = 5000)
    public void flush() {
        var items = new ArrayList<RequestSample>();
        pending.drainTo(items, 2000);
        if (!items.isEmpty()) {
            try {
                repository.recordRequests(items);
            } catch (DataAccessException exception) {
                log.warn("A gravação das métricas de requisição falhou.");
            }
        }
    }

    @Scheduled(fixedDelay = 3_600_000)
    public void trim() {
        repository.trim(LocalDateTime.now(clock).minusDays(7));
    }
}
