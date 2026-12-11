package com.workzenhr.modules.platformadmin.application;

import java.util.List;

/**
 * Port of the {@code getMonitoring} return shape
 * ({@code monitoring.service.server.ts} / {@code MonitoringPayload} in UI).
 * {@code recentErrors.code} is string|number in TS; normalized to String here
 * (consumer formats it as text) — see docs uncertainties.
 */
public record MonitoringDto(
        HealthDto health,
        List<TenantUsageDto> tenantUsage,
        List<RecentApiErrorDto> recentErrors,
        List<DemoRequestSummaryDto> demoRequests) {

    public record HealthDto(
            long uptimeSeconds,
            long dbSizeBytes,
            long activeSessions,
            long tenantCount,
            long employeeCount) {
    }

    public record TenantUsageDto(
            String tenantId,
            String name,
            String slug,
            String status,
            long employees,
            long users,
            long attendanceRecords,
            long storageBytes) {
    }

    public record RecentApiErrorDto(
            String method,
            String path,
            String code,
            String message,
            String at) {
    }
}
