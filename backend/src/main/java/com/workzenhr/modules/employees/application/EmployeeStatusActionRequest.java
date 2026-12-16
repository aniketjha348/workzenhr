package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Mirror of {@code EmployeeStatusActionSchema}: action is one of
 * activate | deactivate | exit | reinstate; {@code exitDate} (YYYY-MM-DD)
 * is required by the service when action=exit.
 */
public record EmployeeStatusActionRequest(
        @NotBlank String action,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String exitDate) {
}
