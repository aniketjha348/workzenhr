package com.workzenhr.modules.platformadmin.application;

/**
 * Monitoring aggregation — interface only (no impl in this port wave).
 * Port of {@code monitoring.service.server.ts} (DB size via
 * {@code pg_database_size}, active sessions, per-tenant usage groups,
 * recent API errors from the HTTP layer, latest 50 demo requests). Read-only.
 */
public interface MonitoringService {

    MonitoringDto getMonitoring();
}
