package com.workzenhr.platform.tenant;

import java.math.BigDecimal;

/**
 * Leave-owned encashment projection for full-and-final settlement: unused,
 * non-pending paid-leave days for the leave year of the given date, including
 * the tenant's dynamic carry-forward rule. Implemented by the leave module,
 * which owns balances, carry-forward caps and the leave-year policy.
 */
public interface LeaveEncashmentPort {

    /** Encashable paid-leave days for the employee on {@code onDate}; {@code 0} when none. */
    BigDecimal encashableDays(String tenantId, String employeeId, String onDate);
}
