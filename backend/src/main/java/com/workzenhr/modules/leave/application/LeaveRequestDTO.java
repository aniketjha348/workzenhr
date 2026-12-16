package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Port of TS {@code LeaveRequestDTO} (services/leave-dto.server.ts mapper).
 * {@code startDate}/{@code endDate} stay YYYY-MM-DD strings as in Prisma.
 */
public record LeaveRequestDTO(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        String leaveTypeId,
        String leaveTypeName,
        String colorKey,
        String startDate,
        String endDate,
        BigDecimal days,
        String reason,
        String status,
        String reviewerEmail,
        String reviewNote,
        Instant reviewedAt,
        Instant createdAt,
        /** V16 half-day flag (appended; null on legacy rows treated as false). */
        Boolean halfDay) {
}
