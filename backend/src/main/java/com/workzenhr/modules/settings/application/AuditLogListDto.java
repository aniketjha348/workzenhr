package com.workzenhr.modules.settings.application;

import java.util.List;

/**
 * Mirrors the TS audit-list return {@code { rows, total, page, pageSize }}
 * (the shared {@code ListResponse<AuditLogDTO>} shape the UI consumes).
 */
public record AuditLogListDto(
        List<AuditLogDto> rows, long total, int page, int pageSize) {
}
