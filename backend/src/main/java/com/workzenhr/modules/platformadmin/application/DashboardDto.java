package com.workzenhr.modules.platformadmin.application;

import java.util.List;

/**
 * Port of the {@code getDashboard} return shape
 * ({@code dashboard.service.server.ts} / {@code DashboardPayload} in UI).
 * Cross-domain aggregate: tenants (platform) + employees/users (tenant/auth)
 * + subscriptions/payments/plans (billing, by id/projection only).
 */
public record DashboardDto(
        KpisDto kpis,
        List<GrowthPointDto> growth,
        List<PlanMixDto> planMix,
        List<TenantDto> recentTenants,
        List<AuditLogDto> recentAudit,
        DemoRequestsBlockDto demoRequests) {

    public record KpisDto(
            long totalTenants,
            long activeTenants,
            long suspendedTenants,
            long trialTenants,
            long totalEmployees,
            long totalUsers,
            double mrr,
            double monthlyRevenue,
            long newThisMonth) {
    }

    public record GrowthPointDto(
            String month,
            long tenants,
            long employees) {
    }

    public record PlanMixDto(
            String planKey,
            String planName,
            long count) {
    }

    public record DemoRequestsBlockDto(
            long total,
            List<DemoRequestSummaryDto> latest) {
    }
}
