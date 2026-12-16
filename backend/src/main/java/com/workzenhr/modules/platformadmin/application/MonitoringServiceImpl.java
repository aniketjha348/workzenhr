package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import java.lang.management.ManagementFactory;
import java.time.LocalDateTime;
import java.util.List;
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
 *       repository; employees/attendance/storage stay 0 (employees /
 *       attendance / documents read contracts deferred  -  never fabricated).</li>
 *   <li>{@code demoRequests} is the latest-50 triage list from the demo
 *       repository (TS cap).</li>
 * </ul>
 *
 * <p><b>Deferred (0/empty, never invented):</b> {@code dbSizeBytes} needs
 * {@code pg_database_size} via a native query in the infrastructure layer  - 
 * heap usage from {@code MemoryMXBean} is a real JVM number but does NOT
 * fit this field's meaning (database size), so it is deliberately not
 * mislabeled into it; likewise processor count has no DTO field to land in.
 * {@code employeeCount} is employees-owned (0) and {@code recentErrors} has
 * no HTTP-layer source in this wave (empty).
 */
@Service
@Transactional(readOnly = true)
public class MonitoringServiceImpl implements MonitoringService {

    private static final String STATUS_DELETED = "DELETED";

    private final TenantRepository tenantRepository;
    private final TenantUserRepository tenantUserRepository;
    private final DemoRequestRepository demoRequestRepository;
    private final SessionRepository sessionRepository;

    public MonitoringServiceImpl(TenantRepository tenantRepository,
                                 TenantUserRepository tenantUserRepository,
                                 DemoRequestRepository demoRequestRepository,
                                 SessionRepository sessionRepository) {
        this.tenantRepository = tenantRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.demoRequestRepository = demoRequestRepository;
        this.sessionRepository = sessionRepository;
    }

    @Override
    public MonitoringDto getMonitoring() {
        long uptimeSeconds = Math.max(ManagementFactory.getRuntimeMXBean().getUptime() / 1000L, 0);
        long tenantCount = tenantRepository.countByStatusNot(STATUS_DELETED);
        long activeSessions = activeSessionCount();

        MonitoringDto.HealthDto health = new MonitoringDto.HealthDto(
                uptimeSeconds,
                0, // dbSizeBytes: pg_database_size deferred (see class javadoc); heap is not DB size.
                activeSessions,
                tenantCount,
                0); // employeeCount: employees-owned, deferred.

        List<Tenant> tenants = tenantRepository.findAllByStatusNotOrderByCreatedAtAsc(STATUS_DELETED);
        List<MonitoringDto.TenantUsageDto> tenantUsage =
                (tenants == null ? List.<Tenant>of() : tenants).stream()
                        .map(this::toTenantUsage).toList();

        List<DemoRequestSummaryDto> demoRequests = demoRequestRepository.findTop50ByOrderByCreatedAtDesc()
                .stream().map(PlatformAdminDtos::toDemoRequestSummaryDto).toList();

        return new MonitoringDto(
                health,
                tenantUsage,
                List.of(), // recentErrors: HTTP-layer source deferred.
                demoRequests);
    }

    private MonitoringDto.TenantUsageDto toTenantUsage(Tenant tenant) {
        List<TenantUser> users = tenantUserRepository
                .findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenant.getId());
        long userCount = users == null ? 0 : users.size();
        return new MonitoringDto.TenantUsageDto(
                tenant.getId(),
                tenant.getName(),
                tenant.getSlug(),
                tenant.getStatus(),
                0, // employees: deferred.
                userCount,
                0, // attendanceRecords: deferred.
                0); // storageBytes: deferred.
    }

    private long activeSessionCount() {
        List<Session> sessions = sessionRepository.findAll();
        if (sessions == null) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        return sessions.stream()
                .filter(session -> session.getRevokedAt() == null)
                .filter(session -> session.getExpiresAt() != null && session.getExpiresAt().isAfter(now))
                .count();
    }
}
