package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.ShiftSwapStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** V13 swap/change request row. */
public record ShiftSwapDTO(
        String id,
        String tenantId,
        String requesterEmployeeId,
        String targetEmployeeId,
        String requestedShiftId,
        LocalDate swapDate,
        String reason,
        ShiftSwapStatus status,
        String approverEmail,
        String reviewNote,
        LocalDateTime decidedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
