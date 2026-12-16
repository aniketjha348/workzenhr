package com.workzenhr.modules.approvals.application;

import java.math.BigDecimal;

/**
 * Request facts matched against level criteria. Mirrors {@code ApprovalContext}
 * in TypeScript {@code approval-chain.ts} (all fields optional).
 * TODO(cross-module): leaveTypeId/departmentId refer to leave/org modules; kept as ids.
 */
public record ApprovalContext(
        BigDecimal days, String leaveTypeId, String departmentId, BigDecimal amount) {
}
