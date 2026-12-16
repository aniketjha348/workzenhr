package com.workzenhr.modules.reports.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.util.Optional;

/**
 * Tenant resolution for the reports read model: always server-side state,
 * never a request parameter. A tenant session wins over the host-derived
 * context (the boundary filter also enforces host == session, but reports
 * stay safe even if a request reaches them without that tie).
 */
final class ReportTenant {

    private ReportTenant() {
    }

    static String tenantId() {
        Optional<CurrentUser> session = SessionContextHolder.currentUser();
        if (session.isPresent() && session.get().scope() == SessionScope.TENANT) {
            String tenantId = session.get().tenantId();
            if (tenantId == null || tenantId.isBlank()) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Tenant context is required.");
            }
            return tenantId;
        }
        TenantContext context = TenantContextHolder.get()
                .orElseThrow(() -> new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Tenant context is required."));
        return context.tenantId();
    }
}
