package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Port of TS {@code LeaveBalanceQuerySchema}. Default year = current
 * leave year in the tenant timezone (service impl).
 */
public record LeaveBalanceQuery(
        @Min(2000) @Max(2200) Integer year,
        @Size(max = 64) String employeeId) {
}
