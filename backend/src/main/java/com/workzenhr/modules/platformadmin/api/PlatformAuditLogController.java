package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.platformadmin.application.AuditLogDto;
import com.workzenhr.modules.platformadmin.application.ListResponseDto;
import com.workzenhr.modules.platformadmin.application.PlatformAuditLogListQueryDto;
import com.workzenhr.modules.platformadmin.application.PlatformAuditLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Port of {@code GET /api/v1/platform/audit-logs} (SUPPORT+). */
@RestController
@RequestMapping("/api/v1/platform/audit-logs")
public class PlatformAuditLogController {

    private final PlatformAuditLogService platformAuditLogService;

    public PlatformAuditLogController(PlatformAuditLogService platformAuditLogService) {
        this.platformAuditLogService = platformAuditLogService;
    }

    @GetMapping
    public ApiResponse<ListResponseDto<AuditLogDto>> listPlatformAuditLogs(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String actor,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int pageSize) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        PlatformAuditLogListQueryDto query = new PlatformAuditLogListQueryDto(
                search, actor,
                PlatformActorResolver.clampPage(page),
                PlatformActorResolver.clampPageSize(pageSize));
        return ApiResponse.ok(platformAuditLogService.listPlatformAuditLogs(query));
    }
}
