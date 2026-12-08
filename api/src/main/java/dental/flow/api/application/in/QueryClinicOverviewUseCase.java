package dental.flow.api.application.in;

import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicOverviewResponseDTO;
import dental.flow.api.domain.dashboard.ClinicOverviewData.Recall;

public interface QueryClinicOverviewUseCase {
    ClinicOverviewResponseDTO query(Integer year, Integer month, Long clinicId, Long dentistId);

    Recall recall(Long clinicId, int offset, int limit);
}
