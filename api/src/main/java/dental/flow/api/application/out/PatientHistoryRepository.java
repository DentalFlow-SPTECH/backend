package dental.flow.api.application.out;

import dental.flow.api.adapters.rest.in.controller.dto.response.PatientHistoryResponseDTO;

public interface PatientHistoryRepository {
    PatientHistoryResponseDTO history(Long clinicId, Long patientId, boolean includePayments);
}
