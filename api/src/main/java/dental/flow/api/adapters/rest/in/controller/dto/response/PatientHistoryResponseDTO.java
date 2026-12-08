package dental.flow.api.adapters.rest.in.controller.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record PatientHistoryResponseDTO(List<Visit> visits, List<Payment> payments) {
    public record Visit(Long id, LocalDateTime scheduledAt, String status, String procedure, String dentist) {}

    public record Payment(Long id, LocalDate date, String paymentCode, String procedure, BigDecimal value) {}
}
