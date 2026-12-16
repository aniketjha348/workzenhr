package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Read-only display summary of one attendance correction for the approvals
 * inbox. Foundation contract so approvals never imports the attendance
 * module; the adapter is attendance-owned.
 */
public interface CorrectionApprovalSummaryPort {

    record CorrectionApprovalSummary(
            String employeeName,
            String date,
            String requestedIn,
            String requestedOut,
            String reason) {
    }

    Optional<CorrectionApprovalSummary> summarize(String tenantId, String correctionId);
}
