package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Port of TS {@code LeaveTypeDTO} + {@code LeaveTypeRow} superset and the
 * Prisma row the TS list/create/patch endpoints actually return
 * (including accrual fields - UI {@code AccrualLeaveTypeRow}).
 */
public record LeaveTypeDTO(
        String id,
        String tenantId,
        String name,
        String code,
        Integer annualQuota,
        Boolean isPaid,
        Boolean requiresApproval,
        Boolean carryForward,
        Integer carryForwardCap,
        String accrualModel,
        BigDecimal accrualAmount,
        BigDecimal accrualCeiling,
        String colorKey,
        String description,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt,
        // V16 policy layer (appended; defaults on legacy rows: NONE/false/null).
        String eligibilityJson,
        String sandwichPolicy,
        Integer sandwichMaxDays,
        Boolean encashmentEligible,
        java.math.BigDecimal encashmentMinBalanceDays,
        java.math.BigDecimal encashmentMaxDays,
        Integer carryForwardExpiryMonths,
        Boolean allowNegativeBalance,
        Boolean futureAccrualAdjust,
        // V64: requests longer than this many counted days need a
        // supporting-document reference; null = no rule.
        Integer documentRequiredAfterDays) {
}
