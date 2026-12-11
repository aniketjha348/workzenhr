package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Patch payload for an employee education row (V15); null means no change. */
public record EducationPatchRequest(
        @Size(max = 120) String institution,
        @Size(max = 120) String degree,
        @Size(max = 120) String fieldOfStudy,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String startDate,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String endDate) {
}
