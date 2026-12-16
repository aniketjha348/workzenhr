package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Patch payload for an employee dependant row (V15); null means no change. */
public record DependantPatchRequest(
        @Size(max = 120) String name,
        @Size(max = 64) String relation,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String dateOfBirth,
        Boolean nominee,
        Integer nomineePct) {
}
