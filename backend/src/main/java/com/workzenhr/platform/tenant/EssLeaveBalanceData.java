package com.workzenhr.platform.tenant;

import java.math.BigDecimal;

/**
 * Cross-module read contract: one leave-balance row for the ESS (My Workspace)
 * page. Defined in {@code platform.tenant} so the employees module (which owns
 * the ESS endpoint) can consume leave data without importing the leave
 * business module (ArchUnit business↔business forbidden).
 *
 * <p>Mirrors the employees-local {@code LeaveBalanceDTO} wire shape used by
 * {@code EssResponse}; the adapter in the leave module maps from its own
 * {@code LeaveBalanceDTO} to this record.
 */
public record EssLeaveBalanceData(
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
