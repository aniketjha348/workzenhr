package com.workzenhr.modules.recruitment.application;

import java.util.List;

/**
 * Port of {@code RecruitmentAnalytics} in {@code types.ts}. {@code avgTimeToHireDays} is rounded to
 * one decimal by the service (0 when there are no hires), matching the TS maths.
 */
public record RecruitmentAnalyticsDTO(
        List<FunnelStageDTO> funnel,
        long openJobs,
        long activeCandidates,
        long interviewsThisWeek,
        long offersOutstanding,
        long hiresThisQuarter,
        double avgTimeToHireDays,
        List<DepartmentCountDTO> byDepartment) {}
