package com.workzenhr.modules.attendance.application;

import java.time.LocalDateTime;

/**
 * One finalized payroll period that locks attendance edits (issue #109).
 * {@code status} is the payroll run status (APPROVED, PAID or LOCKED) and
 * {@code payGroupId} null for a whole-tenant run.
 */
public record AttendancePeriodLockDTO(
        int periodMonth,
        int periodYear,
        String status,
        LocalDateTime lockedAt,
        String payGroupId) {
}
