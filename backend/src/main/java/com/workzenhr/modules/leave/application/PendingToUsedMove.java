package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;

/**
 * Port of TS {@code movePendingToUsed} result
 * (calculators/leave-balance.ts): approve moves reserved days
 * pending -&gt; used, recording the real (possibly clamped) deltas.
 * Fractional since V16 (half-day moves are 0.5).
 */
public record PendingToUsedMove(
        BigDecimal nextPending,
        BigDecimal nextUsed,
        BigDecimal pendingDelta,
        BigDecimal usedDelta) {
}
