package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Patch payload for an employee experience row (V15); null means no change. */
public record ExperiencePatchRequest(
        @Size(max = 120) String employer,
        @Size(max = 120) String jobTitle,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String startDate,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String endDate,
        @Size(max = 400) String description) {
}
