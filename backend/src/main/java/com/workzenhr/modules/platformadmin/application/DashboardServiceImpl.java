package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link DashboardService} implementation  -  repository-sourced subset of
 * TS {@code dashboard.service.server.ts}. Every number below comes from a
 * repository call in this module or the auth foundation:
 *
 * <ul>
 *   <li>tenant KPIs from {@code countByStatus}/{@code count} (total excludes
 *       DELETED, as in TS);</li>
 *   <li>{@code totalUsers} = live (non-soft-deleted) tenant users from auth,
 *       filtered in memory (auth exposes no tenant-scoped count; the TS
 *       live-tenant scoping needs the billing/employees read contracts);</li>
 *   <li>{@code newThisMonth} from a repository count;</li>
 *   <li>12-month cumulative tenant growth from tenant {@code createdAt}s;</li>
 *   <li>recent tenants/audit/demo requests from the top-N repository queries.</li>
 * </ul>
 *
 * <p><b>Deferred (0/empty, never fabricated):</b> {@code trialTenants},
 * {@code mrr} and {@code monthlyRevenue} are billing-owned (subscription
 * status/pricing, paid payments) and stay 0 until billing's read contract
 * lands; {@code totalEmployees} and the growth series' employee counts are
 * employees-owned and stay 0; {@code planMix} is billing-owned and empty.
 * Demo {@code total} is the all-requests count (TS semantics; the DTO has
 * no pending-only field  -  {@code countByStatus("NEW")} remains available
 * on the repository for a future pending badge).
 */
@Service
@Transactional(readOnly = true)
public class DashboardServiceImpl implements DashboardService {

    private static final String STATUS_DELETED = "DELETED";

    private final TenantRepository tenantRepository;
    private final TenantUserRepository tenantUserRepository;
    private final PlatformAuditLogRepository platformAuditLogRepository;
    private final DemoRequestRepository demoRequestRepository;

    public DashboardServiceImpl(TenantRepository tenantRepository,
                                TenantUserRepository tenantUserRepository,
                                PlatformAuditLogRepository platformAuditLogRepository,
                                DemoRequestRepository demoRequestRepository) {
        this.tenantRepository = tenantRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.platformAuditLogRepository = platformAuditLogRepository;
        this.demoRequestRepository = demoRequestRepository;
    }

    @Override
    public DashboardDto getDashboard() {
        long activeTenants = tenantRepository.countByStatus("ACTIVE");
        long suspendedTenants = tenantRepository.countByStatus("SUSPENDED");
        long deletedTenants = tenantRepository.countByStatus(STATUS_DELETED);
        long totalTenants = Math.max(tenantRepository.count() - deletedTenants, 0);

        Instant monthStart = YearMonth.now().atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        long newThisMonth = tenantRepository
                .countByStatusNotAndCreatedAtGreaterThanEqual(STATUS_DELETED, monthStart);

        long totalUsers = liveTenantUserCount();

        DashboardDto.KpisDto kpis = new DashboardDto.KpisDto(
                totalTenants,
                activeTenants,
                suspendedTenants,
                0, // trialTenants: billing-owned, deferred.
                0, // totalEmployees: employees-owned, deferred.
                totalUsers,
                0.0, // mrr: billing-owned, deferred.
                0.0, // monthlyRevenue: billing-owned, deferred.
                newThisMonth);

        List<DashboardDto.GrowthPointDto> growth = growthSeries();

        List<Tenant> recentRows = tenantRepository.findTop6ByStatusNotOrderByCreatedAtDesc(STATUS_DELETED);
        List<TenantDto> recentTenants = (recentRows == null ? List.<Tenant>of() : recentRows).stream()
                .map(PlatformAdminDtos::toTenantDto).toList();

        List<AuditLogDto> recentAudit = platformAuditLogRepository.findTop8ByOrderByCreatedAtDesc().stream()
                .map(PlatformAdminDtos::toAuditLogDto).toList();

        long demoTotal = demoRequestRepository.count();
        List<DemoRequestSummaryDto> latest = demoRequestRepository.findTop5ByOrderByCreatedAtDesc().stream()
                .map(PlatformAdminDtos::toDemoRequestSummaryDto).toList();

        return new DashboardDto(
                kpis,
                growth,
                List.of(), // planMix: billing-owned, deferred.
                recentTenants,
                recentAudit,
                new DashboardDto.DemoRequestsBlockDto(demoTotal, latest));
    }

    private long liveTenantUserCount() {
        List<TenantUser> users = tenantUserRepository.findAll();
        if (users == null) {
            return 0;
        }
        return users.stream().filter(user -> user.getDeletedAt() == null).count();
    }

    /** Cumulative live-tenant counts for the last 12 calendar months (current included). */
    private List<DashboardDto.GrowthPointDto> growthSeries() {
        List<Tenant> all = tenantRepository.findAll();
        List<Instant> createdAts = (all == null ? List.<Tenant>of() : all).stream()
                .filter(tenant -> !STATUS_DELETED.equals(tenant.getStatus()))
                .filter(tenant -> tenant.getCreatedAt() != null)
                .map(Tenant::getCreatedAt)
                .toList();
        YearMonth current = YearMonth.now();
        java.util.List<DashboardDto.GrowthPointDto> points = new java.util.ArrayList<>();
        for (int i = 11; i >= 0; i--) {
            YearMonth month = current.minusMonths(i);
            Instant nextMonthStart = month.plusMonths(1).atDay(1)
                    .atStartOfDay(ZoneOffset.UTC).toInstant();
            long tenants = createdAts.stream().filter(created -> created.isBefore(nextMonthStart)).count();
            // employees per point: employees-owned, deferred (0, like the KPI).
            points.add(new DashboardDto.GrowthPointDto(month.toString(), tenants, 0));
        }
        return points;
    }
}
