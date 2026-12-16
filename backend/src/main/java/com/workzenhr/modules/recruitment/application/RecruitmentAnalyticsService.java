package com.workzenhr.modules.recruitment.application;

/**
 * Recruitment analytics — port of {@code services/analytics.service.server.ts} (interface only).
 * The implementation must preserve: fixed six-stage funnel ordering (zero-filled), Monday-start
 * current-week interview count, calendar-quarter hires, {@code hiredAt ?? updatedAt} COALESCE for
 * time-to-hire, and one-decimal rounding of {@code avgTimeToHireDays}.
 *
 * <p>Cross-module TODO for the implementation: open-job department names (organization module).</p>
 */
public interface RecruitmentAnalyticsService {

    /** GET analytics for the actor's tenant. */
    RecruitmentAnalyticsDTO getAnalytics(AnalyticsActorContext ctx);
}
