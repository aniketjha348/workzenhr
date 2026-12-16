package com.workzenhr.modules.settings.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.settings.application.AuditLogActorContext;
import com.workzenhr.modules.settings.application.AuditLogListDto;
import com.workzenhr.modules.settings.application.AuditLogListQuery;
import com.workzenhr.modules.settings.application.TenantAuditLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/v1/tenant/audit-logs} — port of TS
 * {@code modules/settings/api/audit-logs/route} (permission
 * {@code audit:read}). The tenant now comes from the authenticated session —
 * a client-supplied {@code X-Tenant-Id} can no longer read another workspace's
 * audit trail. Query defaults mirror {@code AuditLogListQuerySchema}
 * (page 1, pageSize 20, max 100 — UI sends pageSize=15).
 */
@RestController
@RequestMapping("/api/v1/tenant/audit-logs")
public class TenantAuditLogController {

    private final TenantAuditLogService tenantAuditLogService;
    private final CurrentUserProvider currentUserProvider;

    public TenantAuditLogController(TenantAuditLogService tenantAuditLogService,
                                    CurrentUserProvider currentUserProvider) {
        this.tenantAuditLogService = tenantAuditLogService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<AuditLogListDto> listTenantAuditLogs(
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize) {
        AuditLogActorContext ctx = new AuditLogActorContext(
                currentUserProvider.requireTenantUser("audit:read").tenantId());
        return ApiResponse.ok(tenantAuditLogService.listTenantAuditLogs(
                ctx, new AuditLogListQuery(search, page, pageSize)));
    }
}
