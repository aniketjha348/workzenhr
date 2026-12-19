package com.workzenhr.modules.performance.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Patch body for a PIP (issue #113). Objectives/check-ins/end date are
 * editable by the employee's manager chain; the outcome state
 * ({@code ACTIVE|COMPLETED|EXTENDED|TERMINATED}) is HR-only.
 */
public record PipPatchRequestDTO(
        List<@Valid PipObjectiveDTO> objectives,
        List<@Valid PipCheckinDTO> checkins,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String endDate,
        @Pattern(regexp = "ACTIVE|COMPLETED|EXTENDED|TERMINATED") String outcome,
        @Size(max = 2000) String outcomeNote
) {
}
