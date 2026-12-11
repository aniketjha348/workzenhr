package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Create payload for an employee education row (V15 profile section). */
public record EducationCreateRequest(
        @NotBlank @Size(max = 120) String institution,
        @NotBlank @Size(max = 120) String degree,
        @Size(max = 120) String fieldOfStudy,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String startDate,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String endDate) {
}
