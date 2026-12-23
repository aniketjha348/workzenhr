package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;
import java.util.List;

/**
 * Port of the {@code getMonitoring} return shape
 * ({@code monitoring.service.server.ts} / {@code MonitoringPayload} in UI).
 * {@code recentErrors.code} is string|number in TS; normalized to String here
 * (consumer formats it as text) — see docs uncertainties.
 *
 * <p>Queue and worker telemetry are appended for the console: {@code queue}
 * is the live background-job queue depth (or {@code available=false} with
 * zeros when the queue cannot be read), and the two last-run records are
 * {@code null} until a run has been recorded or when the optional worker
 * beans are absent/failing.
 */
public record MonitoringDto(
        HealthDto health,
        List<TenantUsageDto> tenantUsage,
        List<RecentApiErrorDto> recentErrors,
        List<DemoRequestSummaryDto> demoRequests,
        QueueDto queue,
        WorkerRunDto lastWorkerRun,
        QueuedRunDto lastQueuedRun) {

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

    public record QueueDto(
            boolean available,
            long pending,
            long processing,
            long dead,
            List<DeadLetterDto> deadLetters) {
    }

    public record DeadLetterDto(
            String id,
            String jobName,
            String trigger,
            String tenantId,
            int attempts,
            Instant enqueuedAt) {
    }

    public record WorkerRunDto(
            String jobName,
            boolean success,
            String message,
            Instant finishedAt,
            Instant startedAt,
            String trigger) {
    }

    public record QueuedRunDto(
            String jobName,
            String trigger,
            String tenantId,
            boolean success,
            String message,
            Instant finishedAt) {
    }
}
