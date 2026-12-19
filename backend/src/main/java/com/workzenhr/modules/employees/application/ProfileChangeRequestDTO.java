package com.workzenhr.modules.employees.application;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One ESS profile change request (issue #108). {@code changes} is the
 * proposed field -> value map (only {@link ProfileChangeField} keys survive
 * validation). Status is PENDING | APPROVED | REJECTED | CANCELLED; decision
 * fields are filled when HR decides.
 */
public record ProfileChangeRequestDTO(
        String id,
        String employeeId,
        String employeeName,
        String requestedByEmail,
        Map<String, String> changes,
        String note,
        String status,
        String decidedByEmail,
        String decisionNote,
        String decidedAt,
        String createdAt) {

    public ProfileChangeRequestDTO {
        changes = changes == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(changes));
    }
}
