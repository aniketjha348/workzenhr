package com.workzenhr.modules.reports.application;

/** {@code OverviewDto.recruitmentSnapshot} — open jobs, active candidates, this-week interviews. */
public record RecruitmentSnapshotDto(long openJobs, long activeCandidates, long interviewsThisWeek) {
}
