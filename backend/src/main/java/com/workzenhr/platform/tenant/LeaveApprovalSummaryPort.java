package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Read-only display summary of one leave request for the approvals inbox.
 * Lives in the tenant foundation so approvals never imports the leave module;
 * the adapter is leave-owned. All lookups are tenant-scoped and ignore
 * soft-deleted rows.
 */
public interface LeaveApprovalSummaryPort {

    record LeaveApprovalSummary(
            String employeeName,
            String leaveTypeName,
            String startDate,
            String endDate,
            String days) {
    }

    Optional<LeaveApprovalSummary> summarize(String tenantId, String leaveRequestId);
}
