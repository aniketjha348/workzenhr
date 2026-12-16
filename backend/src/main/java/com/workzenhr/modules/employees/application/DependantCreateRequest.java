package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Create payload for an employee dependant row (V15 profile section).
 * {@code nomineePct} (optional) is validated by the service to 0..100.
 */
public record DependantCreateRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 64) String relation,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String dateOfBirth,
        Boolean nominee,
        Integer nomineePct) {
}
