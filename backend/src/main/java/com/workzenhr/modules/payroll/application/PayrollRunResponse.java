package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Run summary. Wave R1 appends {@code runType} + {@code payGroupId}
 * (additive wire fields; {@code runType} is never null on the wire --
 * legacy/pre-V19 rows read back as REGULAR).
 */
public record PayrollRunResponse(String id, Integer periodMonth, Integer periodYear, String status, Integer workingDays, Integer employeeCount, BigDecimal totalGross, BigDecimal totalDeductions, BigDecimal totalTds, BigDecimal totalNet, BigDecimal employerCost, String processedBy, String approvedBy, LocalDateTime paidAt, String computeStatus, String lastComputeError, LocalDateTime computedAt, LocalDateTime lockedAt, LocalDateTime reversedAt, String reversalReason, LocalDateTime createdAt, String runType, String payGroupId) {
}
