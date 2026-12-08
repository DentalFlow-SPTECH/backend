package dental.flow.api.application.out;

import dental.flow.api.domain.insurance.InsuranceClaim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

public interface InsuranceClaimRepository {
    record Visit(long id, long mapId, long dentistId, String dentistName, String procedure, LocalDate date,
                 LocalTime time, int lineNumber, BigDecimal mapValue) {}

    record Item(InsuranceClaim claim, Visit visit) {}

    record Event(String action, LocalDate date, LocalDateTime recordedAt, String actor, BigDecimal amount, String note) {}

    record Metric(BigDecimal amount, long count) {}

    record Totals(Metric documents, Metric openDenials, Metric confirmedLoss, long documentsWithoutAmount) {}

    List<Visit> eligible(long clinicId, YearMonth month, Long dentistId, Long mapId);

    Optional<Visit> findEligibleForUpdate(long clinicId, long visitId);

    Optional<Item> find(long clinicId, long id);

    List<Item> list(long clinicId, YearMonth month, Long dentistId);

    List<Item> priorities(long clinicId, YearMonth month, Long dentistId);

    Totals totals(long clinicId, YearMonth month, Long dentistId);

    long insert(InsuranceClaim claim);

    boolean update(InsuranceClaim claim);

    void addEvent(long id, long actorId, Event event);

    List<Event> history(long id);
}
