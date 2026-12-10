package dental.flow.api.application.service;

import dental.flow.api.adapters.rest.out.persistence.repository.SupportRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.SupportRepository.Context;
import dental.flow.api.adapters.rest.out.persistence.repository.SupportRepository.Message;
import dental.flow.api.adapters.rest.out.persistence.repository.SupportRepository.Summary;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Pedidos de ajuda: a clínica abre e responde pelo "Preciso de ajuda"; a equipe técnica responde pela Administração.
 * Situações: ABERTO (novo), EM_ANDAMENTO (a clínica respondeu e a equipe precisa agir),
 * AGUARDANDO_CLINICA (a equipe respondeu) e RESOLVIDO.
 */
@Service
public class SupportTickets {
    public static final List<String> STATUSES = List.of("ABERTO", "EM_ANDAMENTO", "AGUARDANDO_CLINICA", "RESOLVIDO");
    private static final Pattern CPF = Pattern.compile("(?<!\\d)\\d{3}\\.?\\d{3}\\.?\\d{3}-?\\d{2}(?!\\d)");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}&&[^\\n\\t]]");
    private final SupportRepository tickets;
    private final Clock clock;

    public SupportTickets(SupportRepository tickets, Clock clock) {
        this.tickets = tickets;
        this.clock = clock;
    }

    @Transactional
    public Detail open(long clinicId, long userId, String text, Context context) {
        String message = message(text);
        LocalDateTime now = now();
        long id = tickets.create(clinicId, userId, subject(message), sanitize(context), now);
        tickets.addMessage(id, userId, false, message, now);
        return detail(id);
    }

    public List<Summary> mine(long clinicId, long userId) {
        return tickets.mine(userId, clinicId);
    }

    @Transactional
    public Detail readOwn(long id, long clinicId, long userId) {
        requireOwn(id, clinicId, userId);
        tickets.markRead(id);
        return detail(id);
    }

    @Transactional
    public Detail replyFromClinic(long id, long clinicId, long userId, String text) {
        requireOwn(id, clinicId, userId);
        String message = message(text);
        LocalDateTime now = now();
        tickets.addMessage(id, userId, false, message, now);
        tickets.update(id, "EM_ANDAMENTO", false, now);
        return detail(id);
    }

    public Queue queue(String status) {
        if (!STATUSES.contains(status)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Situação de pedido desconhecida.");
        }
        return new Queue(tickets.counts(), tickets.queue(status));
    }

    public Detail read(long id) {
        return detail(id);
    }

    @Transactional
    public Detail replyFromTeam(long id, long adminId, String text) {
        require(id);
        String message = message(text);
        LocalDateTime now = now();
        tickets.addMessage(id, adminId, true, message, now);
        tickets.update(id, "AGUARDANDO_CLINICA", true, now);
        return detail(id);
    }

    @Transactional
    public Detail resolve(long id) {
        var ticket = require(id);
        if (!"RESOLVIDO".equals(ticket.summary().status())) {
            tickets.update(id, "RESOLVIDO", true, now());
        }
        return detail(id);
    }

    private Detail detail(long id) {
        var ticket = require(id);
        return new Detail(ticket.summary(), ticket.context(), tickets.messages(id));
    }

    private SupportRepository.Ticket require(long id) {
        return tickets.find(id).orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Pedido de ajuda não encontrado."));
    }

    private void requireOwn(long id, long clinicId, long userId) {
        var ticket = tickets.find(id).filter(found -> found.clinicId() == clinicId && found.userId() == userId);
        if (ticket.isEmpty()) {
            throw new NotFoundException(Failures.NOT_FOUND, "Pedido de ajuda não encontrado.");
        }
    }

    static String message(String text) {
        String value = text == null ? "" : CONTROL.matcher(text).replaceAll("").strip();
        if (value.isEmpty()) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Conte o que aconteceu.");
        }
        if (value.length() > 2000) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Use até 2.000 caracteres.");
        }
        if (CPF.matcher(value).find()) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Tire o CPF do texto. O pedido não pode ter dados de pacientes.");
        }
        return value;
    }

    /** O assunto é a primeira frase do texto, para a fila não depender de um campo a mais no formulário. */
    static String subject(String message) {
        String first = message.lines().map(String::strip).filter(line -> !line.isEmpty()).findFirst().orElse(message);
        int sentence = first.indexOf(". ");
        if (sentence >= 20) {
            first = first.substring(0, sentence);
        }
        if (first.endsWith(".")) {
            first = first.substring(0, first.length() - 1);
        }
        return first.length() <= 80 ? first : first.substring(0, 79).strip() + "…";
    }

    static Context sanitize(Context context) {
        if (context == null) {
            return new Context(null, null, null, null);
        }
        return new Context(clean(context.screen(), 120), clean(context.version(), 40), clean(context.browser(), 120),
                clean(context.lastError(), 160));
    }

    private static String clean(String value, int limit) {
        if (value == null) {
            return null;
        }
        // Sem parâmetros de endereço: buscas e filtros podem levar nomes de pacientes.
        String text = CONTROL.matcher(value).replaceAll("").replaceAll("\\?\\S*", "").replaceAll("\\s+", " ").strip();
        if (text.isEmpty()) {
            return null;
        }
        if (CPF.matcher(text).find()) {
            text = CPF.matcher(text).replaceAll("•••");
        }
        return text.length() <= limit ? text : text.substring(0, limit);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    public record Detail(Summary summary, Context context, List<Message> messages) {}
    public record Queue(Map<String, Long> counts, List<Summary> items) {}
}
