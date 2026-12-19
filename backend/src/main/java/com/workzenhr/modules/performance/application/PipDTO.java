package com.workzenhr.modules.performance.application;

import java.util.List;

/** PIP row (issue #113): objectives, check-ins and outcome state. */
public record PipDTO(
        String id,
        String employeeId,
        String employeeName,
        String managerEmployeeId,
        String managerName,
        String title,
        String reason,
        List<PipObjectiveDTO> objectives,
        String startDate,
        String endDate,
        List<PipCheckinDTO> checkins,
        String outcome,
        String outcomeNote,
        String createdByEmail,
        String createdAt
) {
}
