package com.workzenhr.modules.platformadmin.application;

/**
 * Dashboard aggregation — interface only (no impl in this port wave).
 * Port of {@code dashboard.service.server.ts} (KPIs, 12-month cumulative
 * growth, plan mix, recent tenants/audit/demo-requests). Read-only and
 * cross-domain: the future impl reads billing/employee data by id/projection.
 */
public interface DashboardService {

    DashboardDto getDashboard();
}
