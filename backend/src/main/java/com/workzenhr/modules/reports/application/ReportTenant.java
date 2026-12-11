package com.workzenhr.modules.reports.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;

/**
 * Tenant resolution for the reports read model: always the server-side context
 * (host-resolved or session-bound), never a request parameter.
 */
final class ReportTenant {

    private ReportTenant() {
    }

    static String tenantId() {
        TenantContext context = TenantContextHolder.get()
                .orElseThrow(() -> new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Tenant context is required."));
        return context.tenantId();
    }
}
