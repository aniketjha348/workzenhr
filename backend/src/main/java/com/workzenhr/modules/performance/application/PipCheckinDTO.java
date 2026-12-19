package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * One scheduled PIP check-in (issue #113): date, note and state
 * ({@code PENDING|DONE|MISSED}).
 */
public record PipCheckinDTO(
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "date must be YYYY-MM-DD") String date,
        @Size(max = 1000) String note,
        @Pattern(regexp = "PENDING|DONE|MISSED") String status
) {
}
