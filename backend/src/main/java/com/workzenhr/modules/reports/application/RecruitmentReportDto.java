package com.workzenhr.modules.reports.application;

import java.util.List;

/** Port of {@code RecruitmentReport} in {@code D:\hrms\src\modules\reports\types.ts}. */
public record RecruitmentReportDto(
        List<RecruitmentFunnelDto> funnel,
        List<RecruitmentTimeToHireDto> timeToHire,
        List<RecruitmentSourceDto> sources) {
}
