package com.workzenhr.modules.reports.application;

/**
 * Tenant dashboard (overview) port — mirrors
 * {@code D:\hrms\src\modules\reports\api\overview\route.ts}
 * ({@code GET /api/v1/tenant/overview}, perm {@code employees:read}).
 * <p>
 * Implementation must resolve tenant + tenant timezone from the security
 * context, and must omit privileged sections without the matching permission:
 * {@code recentActivities} needs {@code audit:read}, {@code pendingLeaveRequests}
 * needs {@code leave:read_all} (TS SEC-01 rule). Cross-module sections also
 * require the owning feature-gated module entitlement ({@code attendance},
 * {@code leave}, {@code recruitment}); denied or unavailable entitlements fail
 * those sections closed.
 */
public interface OverviewService {

    OverviewDto getOverview();
}
