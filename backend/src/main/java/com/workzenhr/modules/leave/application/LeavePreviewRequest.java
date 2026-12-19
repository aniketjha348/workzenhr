package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Preview input for {@code POST /api/v1/tenant/leave/requests/preview}: the
 * same shape a create would carry (minus the reason, which no gate reads),
 * plus an optional target employee for approver/HR staffing context.
 *
 * <p>{@code employeeId} defaults to the caller. A different target requires
 * {@code leave:read_all} or {@code leave:approve} (enforced by the service).
 */
public record LeavePreviewRequest(
        @NotBlank @Size(min = 1) String leaveTypeId,
        @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Expected YYYY-MM-DD") String startDate,
        @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Expected YYYY-MM-DD") String endDate,
        Boolean halfDay,
        @Pattern(regexp = "AM|PM", message = "Expected AM or PM") String halfDaySession,
        @Size(max = 500) String documentNote,
        /** Optional target employee; null/blank = the caller. */
        String employeeId) {

    /** Caller-scoped 3-field construction (tests/consumers that only need the day preview). */
    public LeavePreviewRequest(String leaveTypeId, String startDate, String endDate) {
        this(leaveTypeId, startDate, endDate, null, null, null, null);
    }
}
