package com.workzenhr.modules.attendance.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Mirrors TS {@code ShiftAssignSchema}: {@code shiftId} null clears the
 * explicit assignment (the default shift applies again).
 */
public record ShiftAssignRequest(
        @NotBlank @Size(max = 64) String employeeId, @Size(max = 64) String shiftId) {
}
