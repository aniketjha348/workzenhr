package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;

/**
 * Port of TS {@code LeaveBalanceDTO} + {@code LeaveBalanceRow} superset.
 * {@code carriedForward} is the read-time computed allowance (never the
 * stored column, which the app always writes as 0); {@code available} =
 * max(0, entitled + carriedForward - used - pending). Amounts stay
 * BigDecimal because entitled/accrual credits are Decimal(14,2).
 */
public record LeaveBalanceDTO(
        String employeeId,
        String employeeName,
        String employeeCode,
        String leaveTypeId,
        String leaveTypeName,
        String colorKey,
        Integer year,
        BigDecimal entitled,
        BigDecimal used,
        BigDecimal pending,
        BigDecimal carriedForward,
        BigDecimal available,
        // V16 encashment preview (appended): days encashable given the type's
        // encashment min-balance (retained) + cap, and whether any day is
        // encashable at all. Preview only -- no payout happens here.
        BigDecimal encashmentEligibleDays,
        Boolean encashmentEligible) {
}
