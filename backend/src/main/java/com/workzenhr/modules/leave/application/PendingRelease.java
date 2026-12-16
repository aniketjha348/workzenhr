package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;

/**
 * Port of TS {@code releasePending} result (calculators/leave-balance.ts):
 * clamped pending release so the ledger delta equals the change actually
 * applied (not {@code -days} when a clamp bites). Fractional since V16
 * (half-day releases are 0.5).
 */
public record PendingRelease(BigDecimal nextPending, BigDecimal ledgerDelta) {
}
