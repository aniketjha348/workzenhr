package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;

/**
 * Port of TS {@code LeaveAccrualInput} (calculators/leave-accrual.ts).
 * Dates are YYYY-MM-DD strings (invalid strings treated as absent);
 * {@code ceiling} null = uncapped; {@code alreadyAccruedInCycle} counts
 * against the ceiling headroom.
 */
public record LeaveAccrualInput(
        String model,
        BigDecimal amount,
        String periodStart,
        String periodEnd,
        String joiningDate,
        String leavingDate,
        String cycleStart,
        BigDecimal alreadyAccruedInCycle,
        BigDecimal ceiling) {
}
