package com.workzenhr.modules.employees.application;

import java.math.BigDecimal;

/**
 * Employees-local copy of the leave-owned LeaveBalanceDTO wire shape
 * (leave/types.ts), embedded in employee detail and ESS payloads.
 */
public record LeaveBalanceDTO(
        String leaveTypeId,
        String leaveTypeName,
        String colorKey,
        Integer year,
        BigDecimal entitled,
        BigDecimal used,
        BigDecimal pending,
        BigDecimal carriedForward,
        BigDecimal available) {
}
