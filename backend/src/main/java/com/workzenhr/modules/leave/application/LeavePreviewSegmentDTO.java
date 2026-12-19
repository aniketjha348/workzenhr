package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;

/**
 * One leave-year segment of a previewed request with the balance context the
 * create path would evaluate: the row the reserve would lock (or the lazy
 * zero row it would create), the computed carry-forward allowance, and what
 * would remain after reserving {@code days}.
 */
public record LeavePreviewSegmentDTO(
        Integer year,
        String startDate,
        String endDate,
        BigDecimal days,
        BigDecimal entitled,
        BigDecimal carriedForward,
        BigDecimal used,
        BigDecimal pending,
        BigDecimal available,
        BigDecimal remainingAfter) {
}
