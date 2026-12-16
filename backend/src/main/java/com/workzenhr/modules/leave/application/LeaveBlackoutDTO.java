package com.workzenhr.modules.leave.application;

import java.time.Instant;

/** V16 blackout row; {@code leaveTypeId} null = applies to every leave type. */
public record LeaveBlackoutDTO(
        String id,
        String tenantId,
        String leaveTypeId,
        String dateFrom,
        String dateTo,
        String reason,
        Instant createdAt,
        Instant updatedAt) {
}
