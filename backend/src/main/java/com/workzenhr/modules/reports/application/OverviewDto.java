package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * Tenant dashboard payload — port of the overview route response
 * ({@code D:\hrms\src\modules\reports\api\overview\route.ts}) and the frontend
 * {@code OverviewDTO} ({@code ui/DashboardShared.tsx}). Every section is borrowed
 * data owned by other modules (see {@code docs/modules/reports.md}); the nested
 * DTOs below are local read-model projections of those owners' shapes.
 * <p>
 * Note: the TS server also returns a {@code perDay} series that the frontend
 * {@code OverviewDTO} type omits — kept here for payload fidelity.
 */
public record OverviewDto(
        OverviewKpisDto kpis,
        List<AttendanceTrendDto> attendanceTrend,
        List<AttendancePerDayDto> perDay,
        List<DepartmentCountDto> deptDistribution,
        List<UpcomingBirthdayDto> upcomingBirthdays,
        List<UpcomingAnniversaryDto> upcomingAnniversaries,
        List<OverviewPendingLeaveDto> pendingLeaveRequests,
        List<OverviewActivityDto> recentActivities,
        RecruitmentSnapshotDto recruitmentSnapshot,
        List<OverviewWhosOutDto> whosOut,
        long whosOutTotal,
        List<OverviewHolidayDto> upcomingHolidays) {
}
