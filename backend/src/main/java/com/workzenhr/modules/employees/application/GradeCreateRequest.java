package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Create payload for organization kind {@code grades} (V15). */
public record GradeCreateRequest(
        @NotBlank @Size(max = 80) String name,
        Integer level,
        @Size(max = 400) String description) {
}
