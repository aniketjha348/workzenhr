package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/**
 * Port of {@code TaskListQuerySchema} in {@code validators/task.schema.ts}
 * (GET /lifecycle/tasks query params). Null filters mean "no filter";
 * page defaults to 1 and pageSize to 20 in the service, as in TS.
 */
public record TaskListQueryDto(
        @Pattern(regexp = "ONBOARDING|EXIT") String kind,
        @Pattern(regexp = "PENDING|IN_PROGRESS|DONE|BLOCKED") String status,
        String employeeId,
        @Min(1) Integer page,
        @Min(1) @Max(100) Integer pageSize) {
}
