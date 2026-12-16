package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code ExitCancelSchema} in {@code validators/exit.schema.ts} (status is the literal "CANCELLED"). */
public record ExitCancelRequestDto(
        @NotBlank @Pattern(regexp = "CANCELLED") String status,
        @Size(max = 1000) String notes) {
}
