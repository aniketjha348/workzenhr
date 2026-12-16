package com.workzenhr.modules.performance.application;

import java.util.List;

/** Port of the overview response built in overview.service.server.ts. */
public record PerformanceOverviewDTO(
        List<PerformanceCycleSummaryDTO> cycles,
        List<GoalDTO> myGoals,
        List<PerformanceReviewDTO> myReviews
) {
}
