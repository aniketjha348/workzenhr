package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Create payload for an employee experience row (V15 profile section). */
public record ExperienceCreateRequest(
        @NotBlank @Size(max = 120) String employer,
        @NotBlank @Size(max = 120) String jobTitle,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String startDate,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String endDate,
        @Size(max = 400) String description) {
}
