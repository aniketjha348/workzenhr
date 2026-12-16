package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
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
 * <p><b>Cross-module KPIs:</b> when a {@link PlatformInsightsReader} is wired
 * (production), {@code trialTenants}, {@code mrr}, {@code monthlyRevenue},
 * {@code totalEmployees}, the growth-series employee counts, {@code planMix}
 * and the recent-tenant subscription/employee enrichment come from
 * {@link PlatformInsightsReader} (billing/employees SQL, TS formulas).
 * Without a reader (legacy/test wiring) those fields stay 0/empty — never
 * fabricated; a failing reader degrades to zero instead of failing the
 * dashboard. Demo {@code total} is the all-requests count (TS semantics; the
 * DTO has no pending-only field  -  {@code countByStatus("NEW")} remains
 * available on the repository for a future pending badge).
 */
@Service
@Transactional(readOnly = true)
public class DashboardServiceImpl implements DashboardService {

    private static final String STATUS_DELETED = "DELETED";

    private final TenantRepository tenantRepository;
    private final TenantUserRepository tenantUserRepository;
    private final PlatformAuditLogRepository platformAuditLogRepository;
    private final DemoRequestRepository demoRequestRepository;
    // Optional cross-module read projection (billing/employees/documents SQL).
    // Null in legacy/test wiring: KPI fields stay 0/empty, never fabricated.
    private PlatformInsightsReader insightsReader;

    public DashboardServiceImpl(TenantRepository tenantRepository,
                                TenantUserRepository tenantUserRepository,
                                PlatformAuditLogRepository platformAuditLogRepository,
                                DemoRequestRepository demoRequestRepository) {
        this.tenantRepository = tenantRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.platformAuditLogRepository = platformAuditLogRepository;
        this.demoRequestRepository = demoRequestRepository;
    }

    @Autowired(required = false)
    public void setInsightsReader(PlatformInsightsReader insightsReader) {
        this.insightsReader = insightsReader;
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
        Map<String, Long> employeesByTenant = liveEmployeesByTenant();
        long totalEmployees = employeesByTenant.values().stream().mapToLong(Long::longValue).sum();
        long trialTenants = insightsReader == null ? 0L : safeLong(insightsReader::countTrialSubscriptions);
        double mrr = insightsReader == null ? 0.0 : safeDouble(insightsReader::mrrRupees);
        double monthlyRevenue = insightsReader == null ? 0.0
                : safeRevenue(insightsReader, monthStart);

        DashboardDto.KpisDto kpis = new DashboardDto.KpisDto(
                totalTenants,
                activeTenants,
                suspendedTenants,
                trialTenants,
                totalEmployees,
                totalUsers,
                mrr,
                monthlyRevenue,
                newThisMonth);

        List<DashboardDto.GrowthPointDto> growth = growthSeries();

        List<Tenant> recentRows = tenantRepository.findTop6ByStatusNotOrderByCreatedAtDesc(STATUS_DELETED);
        List<Tenant> recentList = recentRows == null ? List.of() : recentRows;
        Map<String, PlatformInsightsReader.SubscriptionInfo> recentSubs = subscriptionsFor(recentList);
        List<TenantDto> recentTenants = recentList.stream()
                .map(tenant -> PlatformAdminDtos.toTenantDto(tenant,
                        employeesByTenant.getOrDefault(tenant.getId(), 0L),
                        recentSubs.get(tenant.getId())))
                .toList();

        List<AuditLogDto> recentAudit = platformAuditLogRepository.findTop8ByOrderByCreatedAtDesc().stream()
                .map(PlatformAdminDtos::toAuditLogDto).toList();

        long demoTotal = demoRequestRepository.count();
        List<DemoRequestSummaryDto> latest = demoRequestRepository.findTop5ByOrderByCreatedAtDesc().stream()
                .map(PlatformAdminDtos::toDemoRequestSummaryDto).toList();

        List<DashboardDto.PlanMixDto> planMix = insightsReader == null ? List.of()
                : safeList(insightsReader::planMix).stream()
                        .map(row -> new DashboardDto.PlanMixDto(row.planKey(), row.planName(), row.count()))
                        .toList();

        return new DashboardDto(
                kpis,
                growth,
                planMix,
                recentTenants,
                recentAudit,
                new DashboardDto.DemoRequestsBlockDto(demoTotal, latest));
    }

    private long liveTenantUserCount() {
        if (insightsReader != null) {
            long scoped = safeLong(insightsReader::countLiveTenantUsers);
            return scoped;
        }
        // COUNT(*) over live users instead of loading the whole user table.
        return tenantUserRepository.countByDeletedAtIsNull();
    }

    private Map<String, Long> liveEmployeesByTenant() {
        if (insightsReader == null) {
            return Map.of();
        }
        try {
            Map<String, Long> rows = insightsReader.liveEmployeesByTenant();
            return rows == null ? Map.of() : rows;
        } catch (RuntimeException ex) {
            return Map.of();
        }
    }

    private Map<String, PlatformInsightsReader.SubscriptionInfo> subscriptionsFor(List<Tenant> tenants) {
        if (insightsReader == null || tenants.isEmpty()) {
            return Map.of();
        }
        List<String> ids = tenants.stream().map(Tenant::getId).toList();
        try {
            Map<String, PlatformInsightsReader.SubscriptionInfo> rows =
                    insightsReader.subscriptionsByTenant(ids);
            return rows == null ? Map.of() : rows;
        } catch (RuntimeException ex) {
            return Map.of();
        }
    }

    /** Cumulative live-tenant counts for the last 12 calendar months (current included). */
    private List<DashboardDto.GrowthPointDto> growthSeries() {
        List<PlatformInsightsReader.EmployeeBirth> births = insightsReader == null ? List.of()
                : safeList(insightsReader::liveEmployeeBirths);
        Map<String, Instant> liveTenantCreatedAt = new HashMap<>();
        List<Instant> createdAts;
        if (insightsReader == null) {
            List<Instant> rows = tenantRepository.findCreatedAtByStatusNot(STATUS_DELETED);
            createdAts = rows == null ? List.of() : rows;
        } else {
            List<Tenant> liveTenants = tenantRepository.findAllByStatusNotOrderByCreatedAtAsc(STATUS_DELETED);
            List<Tenant> safeTenants = liveTenants == null ? List.of() : liveTenants;
            for (Tenant tenant : safeTenants) {
                if (tenant != null && tenant.getId() != null && tenant.getCreatedAt() != null) {
                    liveTenantCreatedAt.put(tenant.getId(), tenant.getCreatedAt());
                }
            }
            createdAts = List.copyOf(liveTenantCreatedAt.values());
        }
        YearMonth current = YearMonth.now();
        java.util.List<DashboardDto.GrowthPointDto> points = new java.util.ArrayList<>();
        for (int i = 11; i >= 0; i--) {
            YearMonth month = current.minusMonths(i);
            Instant nextMonthStart = month.plusMonths(1).atDay(1)
                    .atStartOfDay(ZoneOffset.UTC).toInstant();
            long tenants = createdAts.stream().filter(created -> created.isBefore(nextMonthStart)).count();
            // TS: employees of the tenants that existed by then, created before nextMonthStart.
            long employees = births.stream()
                    .filter(birth -> birth.createdAt() == null || birth.createdAt().isBefore(nextMonthStart))
                    .filter(birth -> {
                        if (insightsReader == null) {
                            return false;
                        }
                        Instant tenantCreated = liveTenantCreatedAt.get(birth.tenantId());
                        return tenantCreated != null && tenantCreated.isBefore(nextMonthStart);
                    })
                    .count();
            points.add(new DashboardDto.GrowthPointDto(month.toString(), tenants, employees));
        }
        return points;
    }

    private double safeRevenue(PlatformInsightsReader reader, Instant monthStart) {
        try {
            return reader.paidRevenueSince(monthStart);
        } catch (RuntimeException ex) {
            return 0.0;
        }
    }

    private static long safeLong(java.util.function.LongSupplier call) {
        try {
            return call.getAsLong();
        } catch (RuntimeException ex) {
            return 0L;
        }
    }

    private static double safeDouble(java.util.function.DoubleSupplier call) {
        try {
            return call.getAsDouble();
        } catch (RuntimeException ex) {
            return 0.0;
        }
    }

    private static <T> List<T> safeList(java.util.function.Supplier<List<T>> call) {
        try {
            List<T> rows = call.get();
            return rows == null ? List.of() : rows;
        } catch (RuntimeException ex) {
            return List.of();
        }
    }
}
