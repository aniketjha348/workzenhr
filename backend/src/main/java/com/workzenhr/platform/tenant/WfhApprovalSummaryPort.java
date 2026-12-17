package com.workzenhr.platform.tenant;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Read-only summary port for WFH_REQUEST approval inbox rows (mirrors
 * {@link LeaveApprovalSummaryPort}). Adapter lives in attendance infrastructure
 * and enriches the generic approvals inbox row with employee name and dates.
 */
public interface WfhApprovalSummaryPort {

    record WfhApprovalSummary(
            String employeeName,
            LocalDate startDate,
            LocalDate endDate,
            BigDecimal days,
            boolean halfDay,
            String status) {
    }

    Optional<WfhApprovalSummary> summarize(String tenantId, String requestId);
}
