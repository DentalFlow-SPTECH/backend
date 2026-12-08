package dental.flow.api.adapters.rest.out.persistence.repository;

import dental.flow.api.adapters.rest.in.controller.dto.response.PatientHistoryResponseDTO;
import dental.flow.api.adapters.rest.in.controller.dto.response.PatientHistoryResponseDTO.Visit;
import dental.flow.api.adapters.rest.in.controller.dto.response.PatientHistoryResponseDTO.Payment;
import dental.flow.api.application.out.PatientHistoryRepository;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Repository
public class PatientHistoryRepositoryImpl implements PatientHistoryRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public PatientHistoryRepositoryImpl(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public PatientHistoryResponseDTO history(Long clinicId, Long patientId, boolean includePayments) {
        var params = Map.of("clinic", clinicId, "patient", patientId);
        List<Visit> visits = jdbc.query("""
                SELECT a.id_agendamento, a.data_hora, a.status, p.nome AS procedure_name, d.nome AS dentist
                FROM agendamento a
                JOIN procedimento p ON p.id_procedimento = a.id_procedimento AND p.id_clinica = a.id_clinica
                JOIN dentista d ON d.id_dentista = a.id_dentista AND d.id_clinica = a.id_clinica
                WHERE a.id_clinica = :clinic AND a.id_paciente = :patient
                ORDER BY a.data_hora DESC, a.id_agendamento DESC
                """, params, (row, index) -> new Visit(row.getLong("id_agendamento"), row.getObject("data_hora", LocalDateTime.class),
                row.getString("status"), row.getString("procedure_name"), row.getString("dentist")));
        List<Payment> payments = !includePayments ? List.of() : jdbc.query("""
                SELECT a.id_atendimento, m.data_mapa, a.codigo_pagamento, p.nome AS procedure_name, a.valor
                FROM atendimento a
                JOIN mapa_diario m ON m.id_mapa_diario = a.id_mapa_diario
                LEFT JOIN agendamento ag ON ag.id_agendamento = a.id_agendamento AND ag.id_clinica = m.id_clinica
                LEFT JOIN procedimento p ON p.id_procedimento = COALESCE(a.id_procedimento, ag.id_procedimento)
                    AND p.id_clinica = m.id_clinica
                WHERE m.id_clinica = :clinic AND COALESCE(a.id_paciente, ag.id_paciente) = :patient
                ORDER BY m.data_mapa DESC, a.id_atendimento DESC
                """, params, (row, index) -> new Payment(row.getLong("id_atendimento"), row.getObject("data_mapa", LocalDate.class),
                row.getString("codigo_pagamento"), row.getString("procedure_name"), row.getBigDecimal("valor")));
        return new PatientHistoryResponseDTO(visits, payments);
    }
}
