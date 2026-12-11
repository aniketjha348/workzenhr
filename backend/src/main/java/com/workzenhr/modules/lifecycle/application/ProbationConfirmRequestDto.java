package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code ProbationConfirmSchema} in {@code validators/probation.schema.ts}. */
public record ProbationConfirmRequestDto(
        @NotBlank @Size(min = 1, max = 64) String employeeId,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String effectiveDate,
        @Size(max = 300) String note) {
}
