package com.workzenhr.modules.reports.application;

/** {@code OverviewDto.kpis} — presentToday folds PRESENT+LATE+HALF_DAY (TS rule). */
public record OverviewKpisDto(
        long totalEmployees,
        long presentToday,
        long absentToday,
        long onLeaveToday,
        long pendingApprovals,
        long openPositions) {
}
