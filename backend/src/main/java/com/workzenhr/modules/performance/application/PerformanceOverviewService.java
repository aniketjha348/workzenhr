package com.workzenhr.modules.performance.application;

/**
 * Port of {@code getPerformanceOverview} (services/overview.service.server.ts).
 * Cycle rollups are visible only to {@code performance:read_all} /
 * {@code performance:manage_cycles}; everyone else still gets their own
 * goals and submitted reviews.
 */
public interface PerformanceOverviewService {

    PerformanceOverviewDTO getPerformanceOverview(OverviewActorContext ctx);
}
