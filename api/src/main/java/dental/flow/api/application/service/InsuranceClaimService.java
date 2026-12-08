package dental.flow.api.application.service;

import dental.flow.api.application.out.InsuranceClaimRepository;
import dental.flow.api.application.out.InsuranceClaimRepository.Event;
import dental.flow.api.application.out.InsuranceClaimRepository.Item;
import dental.flow.api.application.out.InsuranceClaimRepository.Totals;
import dental.flow.api.application.out.InsuranceClaimRepository.Visit;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.domain.insurance.InsuranceClaim;
import dental.flow.api.domain.insurance.InsuranceClaim.Action;
import dental.flow.api.domain.insurance.InsuranceClaim.Details;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class InsuranceClaimService {
    public record Input(String procedure, String operator, String guide, BigDecimal amount,
                        LocalDate deadline, String missingDocuments) {
        Details details(String procedureName) {
            return new Details(procedureName, operator, guide, amount, deadline, missingDocuments);
        }
    }

    public record Detail(Item item, List<Event> history) {}

    public record Overview(Totals totals, List<Item> priorities) {}

    private final InsuranceClaimRepository repository;
    private final Clock clock;

    public InsuranceClaimService(InsuranceClaimRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public List<Visit> eligible(long clinicId, int year, int month, Long dentistId, Long mapId) {
        return repository.eligible(clinicId, period(year, month), dentistId, mapId);
    }

    public List<Item> list(long clinicId, int year, int month, Long dentistId) {
        return repository.list(clinicId, period(year, month), dentistId);
    }

    public Overview summary(long clinicId, int year, int month, Long dentistId) {
        YearMonth period = period(year, month);
        return new Overview(repository.totals(clinicId, period, dentistId), repository.priorities(clinicId, period, dentistId));
    }

    public Detail get(long clinicId, long id) {
        return new Detail(find(clinicId, id), repository.history(id));
    }

    @Transactional
    public Detail create(long clinicId, long actorId, long visitId, Input input) {
        Visit visit = repository.findEligibleForUpdate(clinicId, visitId)
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Atendimento de convênio não encontrado em um mapa fechado da clínica."));
        Details details = input.details(visit.procedure() == null ? input.procedure() : visit.procedure());
        long id;
        try {
            id = repository.insert(InsuranceClaim.prepare(visitId, details));
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Failures.CLAIM_CONFLICT, "Já existe uma cobrança para este atendimento.", exception);
        }
        addEvent(id, actorId, "CRIADA", LocalDate.now(clock), details.amount(), null);
        return get(clinicId, id);
    }

    @Transactional
    public Detail edit(long clinicId, long actorId, long id, long version, Input input) {
        Item current = find(clinicId, id);
        var claim = current.claim();
        verifyVersion(claim, version);
        String procedure = current.visit().procedure() == null && input.procedure() != null
                ? input.procedure() : claim.details().procedure();
        Details details = input.details(procedure);
        InsuranceClaim changed = claim.edit(details);
        if (details.equals(claim.details())) {
            return get(clinicId, id);
        }
        update(changed);
        addEvent(id, actorId, "DADOS_ATUALIZADOS", LocalDate.now(clock), details.amount(), null);
        return get(clinicId, id);
    }

    @Transactional
    public Detail record(long clinicId, long actorId, long id, long version, Action action,
                         BigDecimal amount, String observation, LocalDate date) {
        Item current = find(clinicId, id);
        var claim = current.claim();
        verifyVersion(claim, version);
        LocalDate today = LocalDate.now(clock);
        LocalDate occurred = date == null ? today : date;
        if (occurred.isBefore(current.visit().date()) || occurred.isAfter(today)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Use uma data entre o dia do atendimento e hoje.");
        }
        String note = InsuranceClaim.optional(observation, 400);
        InsuranceClaim changed = claim.apply(action, amount, note);
        BigDecimal eventAmount = switch (action) {
            case ENVIAR -> claim.details().amount();
            case REGISTRAR_GLOSA -> changed.denied();
            case REGISTRAR_RECUPERACAO -> changed.recovered().subtract(claim.recovered());
            case ENCERRAR -> changed.remaining();
            default -> null;
        };
        update(changed);
        addEvent(id, actorId, action.name(), occurred, eventAmount, note);
        return get(clinicId, id);
    }

    private Item find(long clinicId, long id) {
        return repository.find(clinicId, id)
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Cobrança não encontrada."));
    }

    private static void verifyVersion(InsuranceClaim claim, long expected) {
        if (claim.version() != expected) {
            throw changedBySomeone();
        }
    }

    private void update(InsuranceClaim claim) {
        if (!repository.update(claim)) {
            throw changedBySomeone();
        }
    }

    private void addEvent(long id, long actorId, String action, LocalDate date, BigDecimal amount, String note) {
        repository.addEvent(id, actorId, new Event(action, date, LocalDateTime.now(clock), null, amount, note));
    }

    private static BusinessException changedBySomeone() {
        return new BusinessException(Failures.CLAIM_CONFLICT, "A cobrança foi atualizada. Recarregue a página antes de tentar novamente.");
    }

    private static YearMonth period(int year, int month) {
        if (year < 2000 || year > 9998 || month < 1 || month > 12) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Escolha um mês e um ano válidos.");
        }
        return YearMonth.of(year, month);
    }
}
