package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Read-only display summary of one ESS profile change request for the
 * approvals inbox (issue #108). Lives in the tenant foundation so approvals
 * never imports the employees module; the adapter is employees-owned. All
 * lookups are tenant-scoped.
 */
public interface EmployeeProfileApprovalSummaryPort {

    record EmployeeProfileApprovalSummary(
            String employeeId,
            String employeeName,
            String fieldSummary) {
    }

    Optional<EmployeeProfileApprovalSummary> summarize(String tenantId, String changeRequestId);
}
