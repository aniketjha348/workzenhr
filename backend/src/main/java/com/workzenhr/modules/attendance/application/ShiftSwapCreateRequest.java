package com.workzenhr.modules.attendance.application;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Create a swap/change request for one date. At least one of
 * {@code targetEmployeeId} (swap with that employee) or {@code requestedShiftId}
 * (take that shift on that date) is required — enforced by the service (and
 * the DB CHECK). The requester is always the session employee, never this payload.
 */
public record ShiftSwapCreateRequest(
        @Size(max = 255) String targetEmployeeId,
        @Size(max = 255) String requestedShiftId,
        @NotNull LocalDate swapDate,
        @Size(max = 512) String reason) {
}
