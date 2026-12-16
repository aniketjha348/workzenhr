package com.workzenhr.modules.reports.application;

/** One stage of {@code RecruitmentReport.funnel} (APPLIED..REJECTED, fixed order). */
public record RecruitmentFunnelDto(String stage, long count) {
}
