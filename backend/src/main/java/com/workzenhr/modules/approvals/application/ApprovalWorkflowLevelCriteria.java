package com.workzenhr.modules.approvals.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * Optional gating criteria of one workflow level. Mirrors
 * {@code ApprovalLevelCriteria} in TypeScript {@code approval-chain.ts}
 * (all fields optional on the wire).
 */
public record ApprovalWorkflowLevelCriteria(
        List<String> leaveTypeIds,
        BigDecimal minDays,
        BigDecimal maxDays,
        List<String> departmentIds,
        BigDecimal minAmount,
        BigDecimal maxAmount) {
}
