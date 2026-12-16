package com.workzenhr.modules.platformadmin.application;

/**
 * Platform audit trail read — interface only (no impl in this port wave).
 * Port of {@code platform-audit-log.service.server.ts}
 * (search over summary/action, actor-email filter, newest first, paged).
 */
public interface PlatformAuditLogService {

    ListResponseDto<AuditLogDto> listPlatformAuditLogs(PlatformAuditLogListQueryDto query);
}
