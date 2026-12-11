package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalModule;

/**
 * Input to {@code startApprovalChain}. Mirrors {@code StartChainInput} in the
 * TS start service. {@code employeeId} is the requester's employee id (nullable).
 */
public record StartChainInput(
        String tenantId,
        ApprovalModule module,
        String entityType,
        String entityId,
        String employeeId,
        ApprovalContext context) {
}
