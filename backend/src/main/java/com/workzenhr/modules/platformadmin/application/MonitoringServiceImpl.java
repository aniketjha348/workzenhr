package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.InMemoryApiErrorRecorder;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import java.lang.management.ManagementFactory;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link MonitoringService} implementation  -  repository/JVM-sourced subset
 * of TS {@code monitoring.service.server.ts}.
 *
 * <ul>
 *   <li>{@code health.uptimeSeconds} is the real JVM uptime
 *       ({@code RuntimeMXBean}); {@code tenantCount} is a repository count
 *       excluding DELETED; {@code activeSessions} counts live auth sessions
 *       (unrevoked and unexpired) from the auth repository.</li>
 *   <li>Per-tenant {@code tenantUsage.users} comes from the auth tenant-user
 *       repository; employees/attendance/storage come from the
 *       {@link PlatformInsightsReader} SQL projection when wired (else 0).</li>
 *   <li>{@code health.dbSizeBytes} is {@code pg_database_size(current_database())}
 *       through the reader (0 when unavailable/non-Postgres) and
 *       {@code health.employeeCount} sums the live-employee counts.</li>
 *   <li>{@code recentErrors} is the {@link InMemoryApiErrorRecorder} ring buffer
 *       fed by the shared exception handler on unhandled 500s (newest first,
 *       max 60; empty without a recorder).</li>
 *   <li>{@code demoRequests} is the latest-50 triage list from the demo
 *       repository (TS cap).</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class MonitoringServiceImpl implements MonitoringService {

    private static final String STATUS_DELETED = "DELETED";

    private final TenantRepository tenantRepository;
    private final TenantUserRepository tenantUserRepository;
    private final DemoRequestRepository demoRequestRepository;
    private final SessionRepository sessionRepository;
    // Optional cross-module read projection + recent-errors ring buffer.
    private PlatformInsightsReader insightsReader;
    private InMemoryApiErrorRecorder apiErrorRecorder;

    public MonitoringServiceImpl(TenantRepository tenantRepository,
                                 TenantUserRepository tenantUserRepository,
                                 DemoRequestRepository demoRequestRepository,
                                 SessionRepository sessionRepository) {
        this.tenantRepository = tenantRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.demoRequestRepository = demoRequestRepository;
        this.sessionRepository = sessionRepository;
    }

    @Autowired(required = false)
    public void setInsightsReader(PlatformInsightsReader insightsReader) {
        this.insightsReader = insightsReader;
    }

    @Autowired(required = false)
    public void setApiErrorRecorder(InMemoryApiErrorRecorder apiErrorRecorder) {
        this.apiErrorRecorder = apiErrorRecorder;
    }

    @Override
    public MonitoringDto getMonitoring() {
        long uptimeSeconds = Math.max(ManagementFactory.getRuntimeMXBean().getUptime() / 1000L, 0);
        long tenantCount = tenantRepository.countByStatusNot(STATUS_DELETED);
        long activeSessions = activeSessionCount();
        Map<String, PlatformInsightsReader.ContentCounts> countsByTenant = contentCountsByTenant();
        long employeeCount = countsByTenant.values().stream()
                .mapToLong(PlatformInsightsReader.ContentCounts::employees).sum();
        long dbSizeBytes = insightsReader == null ? 0L : safeDbSize();

        MonitoringDto.HealthDto health = new MonitoringDto.HealthDto(
                uptimeSeconds,
                dbSizeBytes,
                activeSessions,
                tenantCount,
                employeeCount);

        List<Tenant> tenants = tenantRepository.findAllByStatusNotOrderByCreatedAtAsc(STATUS_DELETED);
        List<MonitoringDto.TenantUsageDto> tenantUsage =
                (tenants == null ? List.<Tenant>of() : tenants).stream()
                        .map(tenant -> toTenantUsage(tenant, countsByTenant.get(tenant.getId())))
                        .toList();

        List<DemoRequestSummaryDto> demoRequests = demoRequestRepository.findTop50ByOrderByCreatedAtDesc()
                .stream().map(PlatformAdminDtos::toDemoRequestSummaryDto).toList();

        return new MonitoringDto(
                health,
                tenantUsage,
                recentErrors(),
                demoRequests);
    }

    private MonitoringDto.TenantUsageDto toTenantUsage(Tenant tenant,
                                                       PlatformInsightsReader.ContentCounts counts) {
        long userCount = tenantUserRepository.countByTenantIdAndDeletedAtIsNull(tenant.getId());
        PlatformInsightsReader.ContentCounts resolved = counts == null
                ? PlatformInsightsReader.ContentCounts.ZERO : counts;
        return new MonitoringDto.TenantUsageDto(
                tenant.getId(),
                tenant.getName(),
                tenant.getSlug(),
                tenant.getStatus(),
                resolved.employees(),
                userCount,
                resolved.attendanceRecords(),
                resolved.storageBytes());
    }

    private Map<String, PlatformInsightsReader.ContentCounts> contentCountsByTenant() {
        if (insightsReader == null) {
            return Map.of();
        }
        try {
            Map<String, PlatformInsightsReader.ContentCounts> rows = insightsReader.contentCountsByTenant();
            return rows == null ? Map.of() : rows;
        } catch (RuntimeException ex) {
            return Map.of();
        }
    }

    private long safeDbSize() {
        try {
            return insightsReader.databaseSizeBytes();
        } catch (RuntimeException ex) {
            return 0L;
        }
    }

    private List<MonitoringDto.RecentApiErrorDto> recentErrors() {
        if (apiErrorRecorder == null) {
            return List.of();
        }
        return apiErrorRecorder.recent().stream()
                .map(error -> new MonitoringDto.RecentApiErrorDto(
                        error.method(), error.path(), error.code(), error.message(), error.at()))
                .toList();
    }

    private long activeSessionCount() {
        // Index-friendly COUNT(*) on the session table; loading every session
        // row into memory per poll does not scale with the session history.
        return sessionRepository.countByRevokedAtIsNullAndExpiresAtAfter(LocalDateTime.now());
    }
}
