package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Run summary. Wave R1 appends {@code runType} + {@code payGroupId}
 * (additive wire fields; {@code runType} is never null on the wire --
 * legacy/pre-V19 rows read back as REGULAR).
 */
public record PayrollRunResponse(String id, Integer periodMonth, Integer periodYear, String status, Integer workingDays, Integer employeeCount, BigDecimal totalGross, BigDecimal totalDeductions, BigDecimal totalTds, BigDecimal totalNet, BigDecimal employerCost, String processedBy, String approvedBy, LocalDateTime paidAt, String computeStatus, String lastComputeError, LocalDateTime computedAt, LocalDateTime lockedAt, LocalDateTime reversedAt, String reversalReason, LocalDateTime createdAt, String runType, String payGroupId,
        /**
         * V43 governance signal: the tenant's statutory adviser has signed off
         * the rule version in force for this run's period. Computed at read
         * time from the rule pack, not stored on the run, so it always
         * reflects the pack actually in force. Read-only informational when
         * {@code workzenhr.payroll.statutory-acknowledgment-required} is off;
         * a hard precondition for approval when it is on.
         */
        boolean statutoryAcknowledged) {

    /** Pre-V43 arity: acknowledgment unknown/off — reports unacknowledged. */
    public PayrollRunResponse(String id, Integer periodMonth, Integer periodYear, String status,
                              Integer workingDays, Integer employeeCount, BigDecimal totalGross,
                              BigDecimal totalDeductions, BigDecimal totalTds, BigDecimal totalNet,
                              BigDecimal employerCost, String processedBy, String approvedBy,
                              LocalDateTime paidAt, String computeStatus, String lastComputeError,
                              LocalDateTime computedAt, LocalDateTime lockedAt, LocalDateTime reversedAt,
                              String reversalReason, LocalDateTime createdAt, String runType,
                              String payGroupId) {
        this(id, periodMonth, periodYear, status, workingDays, employeeCount, totalGross,
                totalDeductions, totalTds, totalNet, employerCost, processedBy, approvedBy, paidAt,
                computeStatus, lastComputeError, computedAt, lockedAt, reversedAt, reversalReason,
                createdAt, runType, payGroupId, false);
    }
}
