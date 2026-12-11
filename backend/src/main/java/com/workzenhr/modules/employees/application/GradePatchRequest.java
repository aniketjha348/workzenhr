package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Size;

/** Patch payload for organization kind {@code grades} (V15); null means no change. */
public record GradePatchRequest(
        @Size(max = 80) String name,
        Integer level,
        @Size(max = 400) String description) {
}
