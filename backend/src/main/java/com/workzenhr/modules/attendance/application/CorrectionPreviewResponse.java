package com.workzenhr.modules.attendance.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Dry-run payroll impact of a correction (issue #109): what the record looks
 * like today vs. after approval.
 *
 * <p>{@code currentLopDays}/{@code newLopDays} use the same loss-of-pay
 * mapping as the payroll LOP port: ABSENT = 1.0, HALF_DAY = 0.5, every other
 * status = 0. {@code lopDelta} is new − current, so a positive value adds LOP
 * and a negative one removes it. {@code shortfallMinutes} is expected shift
 * minutes minus the new worked minutes (0 when none/not computable) and is
 * informational: whether a shortfall becomes half-day/absent is a payroll
 * policy decision, not asserted here.
 */
public record CorrectionPreviewResponse(
        String attendanceId,
        LocalDate date,
        String currentStatus,
        Integer currentWorkedMinutes,
        String newStatus,
        Integer newWorkedMinutes,
        int lateMinutes,
        int overtimeMinutes,
        int expectedMinutes,
        BigDecimal currentLopDays,
        BigDecimal newLopDays,
        BigDecimal lopDelta,
        int shortfallMinutes) {
}
