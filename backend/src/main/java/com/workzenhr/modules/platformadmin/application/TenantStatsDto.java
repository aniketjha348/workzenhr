package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;

/** {@code stats} block of {@code GET /api/v1/platform/tenants/{id}} (tenant-query service). */
public record TenantStatsDto(
        long employees,
        long users,
        long attendanceRecords,
        long storageBytes,
        Instant lastActivityAt) {
}
